package kz.siva.app

import android.app.Application
import kz.siva.app.di.initKoin
import kz.siva.app.platform.AppEnv
import kz.siva.app.platform.androidModule
import org.koin.android.ext.koin.androidContext

class SivaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val env = AppEnv(BuildConfig.DEBUG, BuildConfig.DEFAULT_API, BuildConfig.PROD_API, BuildConfig.VERSION_NAME, "Android")
        initKoin(androidModule(this, env)) { androidContext(this@SivaApp) }
    }
}
