package com.streambox.tv.data.parser

import android.util.Xml
import com.streambox.tv.data.local.EpgProgramEntity
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale

object XmltvParser {
    private val dateFormats = listOf(
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
    )

    fun parse(profileId: Long, inputStream: InputStream, maxItems: Int = 5000): List<EpgProgramEntity> {
        val programs = mutableListOf<EpgProgramEntity>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        var eventType = parser.eventType
        var channelId = ""
        var startMs = 0L
        var endMs = 0L
        var title = ""
        var desc = ""
        var inProgramme = false
        var currentTag = ""

        while (eventType != XmlPullParser.END_DOCUMENT && programs.size < maxItems) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag == "programme") {
                        inProgramme = true
                        channelId = parser.getAttributeValue(null, "channel").orEmpty()
                        startMs = parseDate(parser.getAttributeValue(null, "start"))
                        endMs = parseDate(parser.getAttributeValue(null, "stop"))
                        title = ""
                        desc = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inProgramme) {
                        when (currentTag) {
                            "title" -> title += parser.text
                            "desc" -> desc += parser.text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "programme" && inProgramme) {
                        if (channelId.isNotBlank() && title.isNotBlank() && endMs > startMs) {
                            programs.add(
                                EpgProgramEntity(
                                    profileId = profileId,
                                    channelId = channelId,
                                    title = title.trim(),
                                    description = desc.trim(),
                                    startTimeMs = startMs,
                                    endTimeMs = endMs
                                )
                            )
                        }
                        inProgramme = false
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return programs
    }

    private fun parseDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        for (fmt in dateFormats) {
            try {
                val parsed = fmt.parse(raw.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
