package io.github.dumahuch.pogodaapp

import android.app.Application
import io.github.dumahuch.pogodaapp.crash.CrashKeeper

/** Старт процесса: приложение, виджет и фоновые задачи начинаются здесь, поэтому запись падений ставится первой. */
class PogodaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashKeeper(this).install()
    }
}
