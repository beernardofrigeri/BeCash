package br.com.becash.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Cotação em reais por unidade da moeda estrangeira. */
data class Quote(val currency: String, val date: LocalDate, val buy: BigDecimal, val sell: BigDecimal) {
    init {
        require(buy.signum() > 0 && sell.signum() > 0) { "Cotação inválida." }
    }
}

object Exchange {
    /** Quanto de moeda estrangeira se compra com [brlCents] (taxa de venda), sem IOF ou spread. */
    fun fromReais(brlCents: Long, quote: Quote): BigDecimal =
        BigDecimal.valueOf(brlCents, 2).divide(quote.sell, 2, RoundingMode.HALF_EVEN)

    /** Quanto em reais vale o montante estrangeiro (taxa de compra). */
    fun toReais(foreignCents: Long, quote: Quote): BigDecimal =
        BigDecimal.valueOf(foreignCents, 2).multiply(quote.buy).setScale(2, RoundingMode.HALF_EVEN)

    /** Variação percentual passada entre a primeira e a última cotação. Não é previsão. */
    fun variation(quotes: List<Quote>): BigDecimal? {
        val sorted = quotes.sortedBy { it.date }
        if (sorted.size < 2) return null
        val first = sorted.first().sell
        return (sorted.last().sell - first).multiply(BigDecimal(100)).divide(first, 2, RoundingMode.HALF_EVEN)
    }
}
