package br.com.becash.ui

import java.math.BigDecimal
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

private val currency = object : ThreadLocal<NumberFormat>() {
    override fun initialValue(): NumberFormat =
        NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"))
}

internal fun parseCents(text: String): Long {
    val normalized = text.trim().replace(',', '.')
    require(normalized.matches(Regex("""\d+(?:\.\d{1,2})?"""))) { "Informe um valor com até duas casas decimais." }
    return BigDecimal(normalized).movePointRight(2).longValueExact()
}

internal fun decimalText(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

internal fun money(cents: Long): String = currency.get()!!.format(BigDecimal.valueOf(cents, 2))

internal fun money(cents: BigInteger): String = currency.get()!!.format(BigDecimal(cents, 2))

internal fun progress(reserved: Long, target: Long): BigInteger =
    BigInteger.valueOf(reserved).multiply(BigInteger.valueOf(100)).divide(BigInteger.valueOf(target))
