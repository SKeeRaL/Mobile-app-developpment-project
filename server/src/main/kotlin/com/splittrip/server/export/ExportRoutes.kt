package com.splittrip.server.export

import com.splittrip.server.auth.currentUserId
import com.splittrip.server.trips.tripId
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.withCharset
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/** Authenticated `GET /trips/{tripId}/export.csv`: the trip's expenses as a spreadsheet file. */
fun Route.exportRoutes(export: ExportService) {
    get("/trips/{tripId}/export.csv") {
        val file = export.csv(call.currentUserId(), call.tripId())
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file.name).toString(),
        )
        call.respondText(file.content, ContentType.Text.CSV.withCharset(Charsets.UTF_8))
    }
}
