package br.com.becash

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.com.becash.data.FinanceDatabase
import br.com.becash.data.FinanceRepository
import br.com.becash.data.AppearanceSettings
import br.com.becash.ui.BeCashApp
import java.util.Locale

class MainActivity : ComponentActivity() {
    // O app é todo em português: calendário e rótulos de acessibilidade do sistema seguem o mesmo idioma.
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(Locale.forLanguageTag("pt-BR"))
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = FinanceRepository(FinanceDatabase.get(applicationContext))
        val settings = AppearanceSettings(applicationContext)
        setContent { BeCashApp(repository, settings) }
    }
}
