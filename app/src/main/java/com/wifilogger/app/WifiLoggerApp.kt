package com.wifilogger.app

import android.app.Application
import android.content.Context

/**
 * Classe Application: crea il contenitore delle dipendenze (DI manuale,
 * nessuna libreria esterna) all'avvio del processo.
 */
class WifiLoggerApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.initialize()
    }
}

/** Accesso comodo al contenitore da qualsiasi Context. */
val Context.appContainer: AppContainer
    get() = (applicationContext as WifiLoggerApp).container
