package com.splittrip.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Writes an export to the app's cache and opens the share sheet with it as a `.csv` attachment. */
internal object CsvShare {
    fun share(context: Context, tripName: String, csv: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        // One file at a time: an older export is replaced, so the cache never grows.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, fileName(tripName))
        file.writeText(csv, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".exports", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "SplitTrip · $tripName")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Export the expenses"))
    }

    /** Same rule as the server's file name: letters and digits of the trip's name. */
    fun fileName(tripName: String): String {
        val slug = tripName.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(60)
        return "splittrip-${slug.ifEmpty { "trip" }}.csv"
    }
}
