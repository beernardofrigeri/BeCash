package br.com.becash.domain

import java.math.BigInteger
import java.text.Normalizer
import java.time.LocalDate

/** Movimentação realizada, no formato usado pelos cálculos. */
data class Record(
    val id: String,
    val date: LocalDate,
    val type: MovementType,
    val modality: Modality,
    val amountCents: Long,
    val description: String,
    val category: String = "",
)

object Categories {
    /** Ajustes de saldo inicial: entram no saldo, mas não são receita nem despesa. */
    const val ADJUSTMENT = "AJUSTE_INICIAL"

    private val labels = linkedMapOf(
        "ALIMENTACAO" to "Alimentação",
        "TRANSPORTE" to "Transporte",
        "LAZER" to "Lazer",
        "ASSINATURAS" to "Assinaturas",
        "COMPRAS" to "Compras",
        "EDUCACAO" to "Educação",
        "SAUDE" to "Saúde",
        "MORADIA" to "Casa",
        "PRESENTES" to "Presentes",
        "MESADA" to "Mesada e ganhos",
        "OUTROS" to "Outros",
    )

    val selectable: List<String> = labels.keys.toList()

    fun label(key: String): String = when (key) {
        "" -> "Sem categoria"
        ADJUSTMENT -> "Ajuste de saldo inicial"
        else -> labels[key] ?: key
    }

    private val keywords = listOf(
        "ALIMENTACAO" to listOf("ifood", "restaurante", "lanch", "mercado", "supermerc", "padaria", "pizza", "burger", "mcdonald", "acai", "sorvet", "cantina"),
        "TRANSPORTE" to listOf("uber", "99app", "99 tecnologia", "onibus", "metro", "combustivel", "posto ", "bilhete"),
        "ASSINATURAS" to listOf("netflix", "spotify", "prime", "disney", "youtube", "icloud", "google one", "assinatura", "mensalidade"),
        "LAZER" to listOf("steam", "playstation", "xbox", "nintendo", "cinema", "ingresso", "roblox", "jogo"),
        "SAUDE" to listOf("farmacia", "drogar", "droga ", "clinica", "dentista", "academia"),
        "EDUCACAO" to listOf("escola", "curso", "livraria", "papelaria", "faculdade"),
        "COMPRAS" to listOf("shopee", "mercado livre", "mercadolivre", "amazon", "aliexpress", "shein", "loja"),
    )

    /** Sugestão por palavras-chave; o usuário pode corrigir. Vazio quando não há indício. */
    fun suggest(description: String): String {
        val text = " " + normalizeText(description) + " "
        // "Mercado Livre" é loja, não supermercado.
        if ("mercado livre" in text || "mercadolivre" in text) return "COMPRAS"
        return keywords.firstOrNull { (_, words) -> words.any { it in text } }?.first ?: ""
    }
}

/** Minúsculas, sem acentos e com espaços simples, para comparar descrições. */
fun normalizeText(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

fun Iterable<Record>.sumCents(): BigInteger =
    fold(BigInteger.ZERO) { total, record -> total + record.amountCents.toBigInteger() }
