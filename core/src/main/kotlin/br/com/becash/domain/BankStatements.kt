package br.com.becash.domain

import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class BankSource(val label: String) {
    NUBANK_ACCOUNT("Nubank · conta"),
    NUBANK_CARD("Nubank · cartão"),
    OTHER("Extrato importado"),
}

/** Linha de extrato. [signedCents] negativo = dinheiro saindo. */
data class BankLine(val externalId: String, val date: LocalDate, val signedCents: Long, val description: String) {
    val type: MovementType get() = if (signedCents < 0) MovementType.EXPENSE else MovementType.INCOME
    val amountCents: Long get() = Math.absExact(signedCents)
}

data class Statement(val source: BankSource, val lines: List<BankLine>)

/** Somente leitura: interpreta arquivos OFX ou CSV exportados pelo próprio titular no app do banco. */
object StatementParser {
    private const val MAX_LINES = 10_000
    private val brazilian = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun parse(text: String): Statement {
        val content = text.removePrefix("\uFEFF").trim()
        require(content.isNotEmpty()) { "O arquivo está vazio." }
        val statement = if (content.contains("<OFX", ignoreCase = true)) ofx(content) else csv(content)
        require(statement.lines.isNotEmpty()) { "Nenhuma transação encontrada no arquivo." }
        require(statement.lines.size <= MAX_LINES) { "O extrato é grande demais." }
        return statement.copy(lines = statement.lines.filter { it.signedCents != 0L })
    }

    private fun ofx(content: String): Statement {
        val nubank = content.contains("NU PAGAMENTOS", true) || content.contains("Nubank", true) ||
            Regex("<BANKID>\\s*0?260").containsMatchIn(content)
        val card = content.contains("<CCSTMTRS", true)
        val source = when {
            !nubank -> BankSource.OTHER
            card -> BankSource.NUBANK_CARD
            else -> BankSource.NUBANK_ACCOUNT
        }
        val blocks = Regex("<STMTTRN>(.*?)</STMTTRN>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(content).map { it.groupValues[1] }.toList()
        fun tag(block: String, name: String): String? =
            Regex("<$name>([^<\\r\\n]*)", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let(::unescape)
        val raw = blocks.map { block ->
            val posted = tag(block, "DTPOSTED") ?: error("Transação sem data no arquivo OFX.")
            require(posted.length >= 8) { "Data inválida no arquivo OFX." }
            Raw(
                tag(block, "FITID"),
                LocalDate.parse(posted.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE),
                cents(tag(block, "TRNAMT") ?: error("Transação sem valor no arquivo OFX.")),
                tag(block, "MEMO") ?: tag(block, "NAME") ?: "Transação",
            )
        }
        return Statement(source, identify(source, raw))
    }

    private fun csv(content: String): Statement {
        val rows = rows(content)
        require(rows.size >= 2) { "Arquivo CSV sem transações." }
        val header = rows.first().map { normalizeText(it) }
        fun column(vararg names: String) = header.indexOfFirst { it in names }
        val date = column("data", "date")
        val amount = column("valor", "amount")
        val title = column("descricao", "title", "description")
        require(date >= 0 && amount >= 0 && title >= 0) {
            "Formato de CSV não reconhecido. Use o extrato (OFX ou CSV) exportado pelo app do Nubank."
        }
        val id = column("identificador", "id")
        val card = "title" in header && "date" in header
        val source = when {
            card -> BankSource.NUBANK_CARD
            id >= 0 -> BankSource.NUBANK_ACCOUNT
            else -> BankSource.OTHER
        }
        val raw = rows.drop(1).filter { row -> row.any { it.isNotBlank() } }.map { row ->
            require(row.size > maxOf(date, amount, title)) { "Linha incompleta no CSV." }
            val value = cents(row[amount])
            Raw(
                row.getOrNull(id)?.takeIf { id >= 0 && it.isNotBlank() },
                date(row[date]),
                // Na fatura do cartão, compras aparecem positivas.
                if (card) Math.negateExact(value) else value,
                row[title].trim().ifEmpty { "Transação" },
            )
        }
        return Statement(source, identify(source, raw))
    }

    private data class Raw(val id: String?, val date: LocalDate, val cents: Long, val description: String)

    /** Usa o id do banco; sem ele, um resumo do conteúdo, diferenciando linhas idênticas pela ordem. */
    private fun identify(source: BankSource, raw: List<Raw>): List<BankLine> {
        val seen = mutableMapOf<String, Int>()
        return raw.map { item ->
            val externalId = item.id?.take(100)?.let { "${source.name}:$it" } ?: run {
                val key = "${item.date}|${item.cents}|${normalizeText(item.description)}"
                val index = seen.merge(key, 1, Int::plus)!!
                "${source.name}:h${hash(key)}-$index"
            }
            BankLine(externalId, item.date, item.cents, item.description.take(200))
        }.distinctBy { it.externalId }
    }

    private fun hash(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

    private fun date(value: String): LocalDate {
        val text = value.trim()
        return if ("/" in text) LocalDate.parse(text, brazilian) else LocalDate.parse(text.take(10))
    }

    private fun cents(value: String): Long {
        var text = value.trim().removePrefix("+").replace("R$", "").replace(" ", "")
        // Aceita "1.234,56" e "1234.56".
        if (',' in text) text = text.replace(".", "").replace(',', '.')
        require(text.matches(Regex("""-?\d+(\.\d+)?"""))) { "Valor inválido no extrato: $value" }
        return BigDecimal(text).movePointRight(2).stripTrailingZeros().longValueExact()
    }

    private fun unescape(value: String) = value.replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun rows(content: String): List<List<String>> {
        val separator = if (content.substringBefore('\n').count { it == ';' } >
            content.substringBefore('\n').count { it == ',' }
        ) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < content.length) {
            val char = content[index]
            when {
                quoted && char == '"' && content.getOrNull(index + 1) == '"' -> { cell.append('"'); index++ }
                char == '"' -> quoted = !quoted
                !quoted && char == separator -> { row.add(cell.toString()); cell.clear() }
                !quoted && (char == '\n' || char == '\r') -> {
                    if (char == '\r' && content.getOrNull(index + 1) == '\n') index++
                    row.add(cell.toString()); cell.clear()
                    rows.add(row); row = mutableListOf()
                }
                else -> cell.append(char)
            }
            index++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows.filter { it.size > 1 || it.firstOrNull()?.isNotBlank() == true }
    }
}

enum class BankFlag(val message: String, val ignoreByDefault: Boolean) {
    SAVINGS_MOVE("Movimento entre conta e caixinha/RDB: o dinheiro continua seu.", true),
    CARD_PAYMENT("Pagamento de fatura: evite contar junto com as compras do cartão.", false),
    CARD_CREDIT("Pagamento ou estorno na fatura do cartão.", true),
}

object Reconciliation {
    fun flag(line: BankLine, source: BankSource): BankFlag? {
        val text = normalizeText(line.description)
        return when {
            source == BankSource.NUBANK_CARD && line.signedCents > 0 -> BankFlag.CARD_CREDIT
            listOf("aplicacao rdb", "resgate rdb", "caixinha", "dinheiro guardado", "dinheiro resgatado")
                .any { it in text } -> BankFlag.SAVINGS_MOVE
            "pagamento de fatura" in text || "pagamento da fatura" in text -> BankFlag.CARD_PAYMENT
            else -> null
        }
    }

    /** Registro manual com mesmo valor e tipo, em até dois dias de diferença. */
    fun match(line: BankLine, records: List<Record>, alreadyLinked: Set<String>): Record? =
        records.asSequence()
            .filter {
                it.id !in alreadyLinked && it.type == line.type && it.amountCents == line.amountCents &&
                    it.category != Categories.ADJUSTMENT &&
                    kotlin.math.abs(ChronoUnit.DAYS.between(it.date, line.date)) <= 2
            }
            .minByOrNull { kotlin.math.abs(ChronoUnit.DAYS.between(it.date, line.date)) }
}
