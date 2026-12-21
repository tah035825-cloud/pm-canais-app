package com.streambox.tv.data.parser

import com.streambox.tv.data.local.ChannelEntity
import com.streambox.tv.data.local.ContentType
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

object M3uParser {
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]*)"""")

    fun parse(profileId: Long, inputStream: InputStream): List<ChannelEntity> {
        val result = mutableListOf<ChannelEntity>()
        val reader = BufferedReader(InputStreamReader(inputStream))

        var currentName = ""
        var currentCategory = "Geral"
        var currentLogo = ""
        var currentEpgId = ""
        var index = 0

        reader.useLines { lines ->
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val attrs = mutableMapOf<String, String>()
                    attrRegex.findAll(line).forEach { match ->
                        attrs[match.groupValues[1].lowercase()] = match.groupValues[2]
                    }

                    currentCategory = attrs["group-title"].orEmpty().ifBlank { "Geral" }
                    currentLogo = attrs["tvg-logo"].orEmpty()
                    currentEpgId = attrs["tvg-id"].orEmpty()

                    val commaIdx = line.lastIndexOf(',')
                    currentName = if (commaIdx >= 0 && commaIdx < line.lastIndex) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        attrs["tvg-name"].orEmpty().ifBlank { "Canal ${++index}" }
                    }
                } else if (!line.startsWith("#") && currentName.isNotEmpty()) {
                    val urlLower = line.lowercase()
                    val catLower = currentCategory.lowercase()
                    val type = when {
                        catLower.contains("filme") || catLower.contains("movie") ||
                            urlLower.contains("/movie/") || urlLower.endsWith(".mp4") || urlLower.endsWith(".mkv") ->
                            ContentType.MOVIE
                        catLower.contains("serie") || catLower.contains("série") ||
                            urlLower.contains("/series/") ->
                            ContentType.SERIES
                        else -> ContentType.LIVE
                    }
                    val isAdult = catLower.contains("adult") || catLower.contains("+18") ||
                        catLower.contains("xxx") || currentName.contains("+18")

                    result.add(
                        ChannelEntity(
                            profileId = profileId,
                            streamId = "m3u_${index++}",
                            name = currentName,
                            category = currentCategory,
                            logoUrl = currentLogo,
                            streamUrl = line,
                            epgChannelId = currentEpgId,
                            contentType = type.name,
                            isAdult = isAdult
                        )
                    )
                    currentName = ""
                    currentCategory = "Geral"
                    currentLogo = ""
                    currentEpgId = ""
                }
            }
        }
        return result
    }
}
