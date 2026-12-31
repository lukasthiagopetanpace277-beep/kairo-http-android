package com.example.domain

import com.example.data.local.HttpEntryEntity
import com.example.data.local.ScopeRuleEntity

data class SitemapNode(
    val id: String,
    val label: String,
    val fullPath: String,
    val host: String,
    val isHost: Boolean,
    val methods: Set<String>,
    val latestStatus: Int,
    val entryCount: Int,
    val entries: List<HttpEntryEntity>,
    val children: List<SitemapNode>
)

object SitemapBuilder {
    private class MutableNode(
        val id: String,
        val label: String,
        val fullPath: String,
        val host: String,
        val isHost: Boolean
    ) {
        val children = linkedMapOf<String, MutableNode>()
        val entries = mutableListOf<HttpEntryEntity>()

        fun freeze(): SitemapNode {
            val allEntries = collectAllEntries()
            return SitemapNode(
                id = id,
                label = label,
                fullPath = fullPath,
                host = host,
                isHost = isHost,
                methods = allEntries.map { it.method }.toSortedSet(),
                latestStatus = allEntries.maxByOrNull { it.timestamp }?.statusCode ?: 0,
                entryCount = allEntries.size,
                entries = allEntries.sortedByDescending { it.timestamp },
                children = children.values.map { it.freeze() }.sortedBy { it.label }
            )
        }

        private fun collectAllEntries(): List<HttpEntryEntity> {
            val list = mutableListOf<HttpEntryEntity>()
            list.addAll(entries)
            children.values.forEach { list.addAll(it.collectAllEntries()) }
            return list
        }
    }

    fun build(entries: List<HttpEntryEntity>): List<SitemapNode> {
        val hosts = linkedMapOf<String, MutableNode>()

        for (entry in entries) {
            if (entry.host.isBlank()) continue
            val hostKey = "${entry.scheme}://${entry.host}" +
                if ((entry.scheme == "https" && entry.port == 443) || (entry.scheme == "http" && entry.port == 80) || entry.port == 0) {
                    ""
                } else {
                    ":${entry.port}"
                }

            val hostNode = hosts.getOrPut(hostKey) {
                MutableNode(
                    id = "host:$hostKey",
                    label = hostKey,
                    fullPath = "/",
                    host = entry.host,
                    isHost = true
                )
            }

            val segments = entry.path.split("/").filter { it.isNotBlank() }
            if (segments.isEmpty()) {
                hostNode.entries.add(entry)
                continue
            }

            var current = hostNode
            var runningPath = ""
            for (seg in segments) {
                runningPath += "/$seg"
                current = current.children.getOrPut(seg) {
                    MutableNode(
                        id = "path:$hostKey$runningPath",
                        label = "/$seg",
                        fullPath = runningPath,
                        host = entry.host,
                        isHost = false
                    )
                }
            }
            current.entries.add(entry)
        }

        return hosts.values.map { it.freeze() }.sortedBy { it.label }
    }
}

object ScopeMatcher {
    fun isInScope(host: String, rules: List<ScopeRuleEntity>): Boolean {
        val active = rules.filter { it.isEnabled && it.pattern.isNotBlank() }
        if (active.isEmpty()) return true

        val lowerHost = host.lowercase()
        val excludes = active.filter { !it.isInScope }
        if (excludes.any { matchesGlob(lowerHost, it.pattern.trim().lowercase()) }) {
            return false
        }

        val includes = active.filter { it.isInScope }
        if (includes.isEmpty()) return true
        return includes.any { matchesGlob(lowerHost, it.pattern.trim().lowercase()) }
    }

    fun matchesGlob(host: String, pattern: String): Boolean {
        val cleanPattern = pattern
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
        val regexStr = buildString {
            append("^")
            for (c in cleanPattern) {
                when (c) {
                    '*' -> append(".*")
                    '?' -> append(".")
                    '.', '+', '^', '$', '(', ')', '[', ']', '{', '}', '|', '\\' -> {
                        append('\\').append(c)
                    }
                    else -> append(c)
                }
            }
            append("$")
        }
        return runCatching { Regex(regexStr, RegexOption.IGNORE_CASE).matches(host) }.getOrDefault(false)
    }
}

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
            else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
        }
    }

    fun formatDuration(ms: Long): String {
        return if (ms < 1000L) "$ms ms" else "%.2f s".format(ms / 1000.0)
    }
}
