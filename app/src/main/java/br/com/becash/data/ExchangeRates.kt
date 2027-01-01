package br.com.becash.data

import br.com.becash.domain.Quote
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cotações PTAX oficiais do Banco Central (dados abertos). Somente a moeda e o intervalo de
 * datas são enviados; nenhum dado financeiro do usuário sai do aparelho.
 */
object ExchangeRates {
    val currencies = linkedMapOf(
        "USD" to "Dólar americano",
        "EUR" to "Euro",
        "GBP" to "Libra esterlina",
        "CHF" to "Franco suíço",
        "CAD" to "Dólar canadense",
        "JPY" to "Iene",
    )
    private val param = DateTimeFormatter.ofPattern("MM-dd-yyyy")

    fun url(currency: String, from: LocalDate, to: LocalDate): String {
        require(currency in currencies)
        return "https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata/" +
            "CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)" +
            "?@moeda='$currency'&@dataInicial='${from.format(param)}'" +
            "&@dataFinalCotacao='${to.format(param)}'&%24format=json"
    }

    suspend fun fetch(currency: String, today: LocalDate, days: Long = 45): List<RateEntity> =
        withContext(Dispatchers.IO) {
            val connection = URL(url(currency, today.minusDays(days), today)).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parse(currency, body, System.currentTimeMillis())
            } finally {
                connection.disconnect()
            }
        }

    /** Fica com o último boletim de cada dia (o de fechamento, quando já publicado). */
    fun parse(currency: String, body: String, fetchedAt: Long): List<RateEntity> {
        val values = JSONObject(body).getJSONArray("value")
        return (0 until values.length())
            .map { values.getJSONObject(it) }
            .map { item ->
                val quotedAt = item.getString("dataHoraCotacao")
                RateEntity(
                    currency,
                    quotedAt.take(10),
                    BigDecimal(item.get("cotacaoCompra").toString()).toPlainString(),
                    BigDecimal(item.get("cotacaoVenda").toString()).toPlainString(),
                    quotedAt,
                    fetchedAt,
                )
            }
            .sortedBy { it.quotedAt }
            .associateBy { it.date }
            .values.toList()
    }

    fun RateEntity.toQuote() = Quote(currency, LocalDate.parse(date), BigDecimal(buy), BigDecimal(sell))
}
