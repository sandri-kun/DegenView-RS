package org.degen.view

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

class App : Application() {
    companion object {
        lateinit var appContext: Context
        const val CRASH_REPORT_FILE = "last-crash.txt"

        val globalClass
            get() = appContext as App
    }

    override fun onCreate() {
        super.onCreate()
        appContext = this

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val report = StringWriter().also { writer ->
                    throwable.printStackTrace(PrintWriter(writer))
                }.toString()
                openFileOutput(CRASH_REPORT_FILE, MODE_PRIVATE).bufferedWriter().use { writer ->
                    writer.write(report)
                }
                Log.e("DegenView", "Unhandled exception; saved crash report", throwable)

                val intent = Intent(applicationContext, DebugActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra("crash_report_file", CRASH_REPORT_FILE)
                startActivity(intent)
            } catch (reportingError: Throwable) {
                Log.e("DegenView", "Could not open crash report", reportingError)
                previousHandler?.uncaughtException(thread, throwable)
            }
            Process.killProcess(Process.myPid())
            exitProcess(1)
        }
    }
}
