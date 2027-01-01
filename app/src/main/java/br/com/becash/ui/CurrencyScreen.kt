package br.com.becash.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import br.com.becash.data.ExchangeRates
import br.com.becash.data.FinanceRepository
import br.com.becash.data.RateEntity
import br.com.becash.domain.Exchange
import java.io.IOException
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

private val brazil = Locale.forLanguageTag("pt-BR")

private fun rate(value: BigDecimal): String = "R$ " + NumberFormat.getNumberInstance(brazil).apply {
    minimumFractionDigits = 4
    maximumFractionDigits = 4
}.format(value)

private fun number(value: BigDecimal): String = NumberFormat.getNumberInstance(brazil).apply {
    minimumFractionDigits = 2
    maximumFractionDigits = 2
}.format(value)

private fun quotedText(entity: RateEntity): String =
    "${displayDate(entity.date)} ${entity.quotedAt.drop(11).take(5)}".trim()

@Composable
internal fun CurrencyScreen(
    repository: FinanceRepository,
    busy: Boolean,
    perform: Perform,
    notify: (String) -> Unit,
    backLabel: String,
    onBack: () -> Unit,
) {
    val all by repository.rates.collectAsState(initial = emptyList())
    var currency by rememberSaveable { mutableStateOf("USD") }
    var amount by rememberSaveable { mutableStateOf("") }
    var toForeign by rememberSaveable { mutableStateOf(true) }
    val history = remember(all, currency) { all.filter { it.currency == currency }.sortedBy { it.date } }
    val latest = history.lastOrNull()
    val quote = latest?.let { with(ExchangeRates) { it.toQuote() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = BeCashTokens.spacePage, vertical = BeCashTokens.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(BeCashTokens.spaceMedium),
    ) {
        SubPageHeader(backLabel, onBack, "Câmbio", "Cotações PTAX do Banco Central")
        LabeledChips("Moeda") {
            ExchangeRates.currencies.keys.forEach { code ->
                FilterChip(currency == code, { currency = code }, label = { Text(code) })
            }
        }
        val name = ExchangeRates.currencies.getValue(currency)
        if (quote == null) {
            InfoCard(name, "Sem cotação salva", "Conecte-se à internet e toque em Atualizar.")
        } else {
            InfoCard(
                "$name · venda",
                rate(quote.sell),
                "Compra ${rate(quote.buy)} · última cotação disponível: ${quotedText(latest)}",
                highlight = true,
            )
            if (latest.date != LocalDate.now().toString()) {
                BodyNote("Não é a cotação de agora: fins de semana e feriados não têm boletim.")
            }
        }
        BeCashButton(
            enabled = !busy,
            onClick = {
                perform({
                    val rates = try {
                        ExchangeRates.fetch(currency, LocalDate.now())
                    } catch (e: IOException) {
                        throw IOException("Sem conexão com o Banco Central. A última cotação salva continua disponível.", e)
                    }
                    require(rates.isNotEmpty()) { "O Banco Central não retornou cotações para esta moeda." }
                    repository.saveRates(rates)
                }, { notify("Cotações atualizadas.") })
            },
        ) { Text("Atualizar cotações") }

        if (quote != null) {
            SectionHeading("Conversor", "Sem IOF, spread ou taxas do banco")
            LabeledChips("Sentido") {
                FilterChip(toForeign, { toForeign = true }, label = { Text("Reais → $currency") })
                FilterChip(!toForeign, { toForeign = false }, label = { Text("$currency → Reais") })
            }
            AmountField(amount, { amount = it }, if (toForeign) "Valor em reais" else "Valor em $currency", ImeAction.Done)
            val cents = runCatching { parseCents(amount) }.getOrNull()
            if (cents != null) {
                val result = if (toForeign) {
                    "$currency ${number(Exchange.fromReais(cents, quote))}"
                } else {
                    "R$ ${number(Exchange.toReais(cents, quote))}"
                }
                InfoCard("Estimativa com a cotação de ${displayDate(latest.date)}", result)
            }
        }

        if (history.size > 1) {
            val quotes = history.map { with(ExchangeRates) { it.toQuote() } }
            SectionHeading("Histórico salvo", "Taxa de venda")
            BeCashCard {
                Column(Modifier.padding(BeCashTokens.spaceLarge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineChart(
                        history.map { displayDate(it.date).take(5) },
                        quotes.map { it.sell.toFloat() },
                        { rate(quotes[it].sell) },
                    )
                    Exchange.variation(quotes)?.let {
                        Text(
                            "Variação passada no período: ${if (it.signum() > 0) "+" else ""}${number(it)}%",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    BodyNote("Variação passada não indica o que vai acontecer.")
                }
            }
        }
        BodyNote("Só a moeda e as datas são enviadas ao Banco Central. Cotações não entram no backup.")
        Spacer(Modifier.height(16.dp))
    }
}
