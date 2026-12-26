package io.github.dumahuch.pogodaapp.crash

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.R
import java.io.File
import java.io.IOException

/**
 * Письмо разработчику и пересылка отчёта. Приложение само ничего не отправляет: открывает почту или окно «Поделиться» с
 * готовым текстом, дальше решает человек.
 */
class DeveloperContact(private val context: Context) {
    private val address = context.getString(R.string.developer_email)

    /** Адрес задан: без него писать некуда, и строка «Написать разработчику» не показывается. */
    val hasAddress: Boolean get() = address.isNotEmpty()

    /** Письмо с вопросом или замечанием: версия и телефон уже вписаны внизу, спрашивать их не придётся. */
    fun write() {
        val version = AppVersion.read(context)
        val signature = "\n\n\nPogodaApp ${version.name} (${version.code}), Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}"
        mail("PogodaApp ${version.name}", signature)
    }

    fun mailReport(crash: PendingCrash) = mail(SUBJECT, crash.report)

    /** Отчёт текстовым файлом в любое приложение: в сообщение мессенджера он целиком не помещается. */
    fun shareReport(crash: PendingCrash) {
        val file = File(File(context.cacheDir, FOLDER).apply { mkdirs() }, "pogodaapp-report.txt")
        try {
            file.writeText(crash.report)
        } catch (e: IOException) {
            Log.w(TAG, "файл отчёта не записан", e)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, SUBJECT)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        open(Intent.createChooser(send, null))
    }

    private fun mail(subject: String, body: String) {
        // ACTION_SENDTO с mailto: открывает только почтовые приложения.
        val letter = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).fill(subject, body)
        try {
            context.startActivity(letter.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Почтового приложения нет: тот же текст в любое другое.
            open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").fill(subject, body), null))
        }
    }

    private fun Intent.fill(subject: String, body: String): Intent = this
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)

    private fun open(chooser: Intent) = context.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private companion object {
        const val TAG = "PogodaCrash"
        const val SUBJECT = "PogodaApp crash report"

        /** Папка в кэше, из которой файл отдаётся другим приложениям (`res/xml/report_paths.xml`). */
        const val FOLDER = "reports"
    }
}
