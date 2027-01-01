package com.autodiag.core.can

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class CanEventVerificationStatus { CANDIDATE, REVIEWED, VERIFIED, REJECTED }

data class CanEventVerificationRecord(
    val timestampEpochMillis: Long,
    val status: CanEventVerificationStatus,
    val actor: String,
    val note: String,
    val evidenceReferences: List<String> = emptyList(),
) {
    init {
        require(timestampEpochMillis >= 0L)
        require(actor.isNotBlank())
        require(note.isNotBlank())
        require(evidenceReferences.none { it.isBlank() })
    }
}

data class CanEventProvenance(
    val vehiclePlatform: String,
    val vehicleVin: String? = null,
    val ecuIdentity: String? = null,
    val ecuSoftwareVersion: String? = null,
    val adapterFirmware: String,
    val transport: String,
    val bitrate: Int,
    val channel: String,
    val captureConfiguration: Map<String, String>,
    val algorithmVersion: String,
) {
    init {
        require(vehiclePlatform.isNotBlank())
        require(vehicleVin == null || vehicleVin.isNotBlank())
        require(ecuIdentity == null || ecuIdentity.isNotBlank())
        require(ecuSoftwareVersion == null || ecuSoftwareVersion.isNotBlank())
        require(adapterFirmware.isNotBlank())
        require(transport.isNotBlank())
        require(bitrate > 0)
        require(channel.isNotBlank())
        require(algorithmVersion.isNotBlank())
        require(captureConfiguration.keys.none { it.isBlank() })
    }
}

data class CanEventLibraryEntry(
    val id: String,
    val rawCaptureJson: String,
    val provenance: CanEventProvenance,
    val verificationHistory: List<CanEventVerificationRecord>,
) {
    init {
        require(id.isNotBlank())
        require(rawCaptureJson.isNotBlank())
        CanCaptureJson.decode(rawCaptureJson)
        require(verificationHistory.isNotEmpty())
        require(verificationHistory.zipWithNext().all { (a, b) -> b.timestampEpochMillis >= a.timestampEpochMillis }) {
            "verification history must be chronological"
        }
    }

    val rawCaptureSha256: String
        get() = sha256(rawCaptureJson)

    val currentStatus: CanEventVerificationStatus
        get() = verificationHistory.last().status

    companion object {
        internal fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

/** In-memory library and portable, schema-versioned archive codec. */
class CanEventLibrary {
    private val entries = LinkedHashMap<String, CanEventLibraryEntry>()

    fun add(entry: CanEventLibraryEntry) {
        require(!entries.containsKey(entry.id)) { "event id already exists" }
        entries[entry.id] = entry
    }

    fun get(id: String): CanEventLibraryEntry? = entries[id]

    fun all(): List<CanEventLibraryEntry> = entries.values.toList()

    fun export(id: String, includeVin: Boolean = false): String {
        val entry = entries[id] ?: throw IllegalArgumentException("event not found")
        val provenance = entry.provenance
        val provenanceJson = JSONObject()
            .put("vehiclePlatform", provenance.vehiclePlatform)
            .put("adapterFirmware", provenance.adapterFirmware)
            .put("transport", provenance.transport)
            .put("bitrate", provenance.bitrate)
            .put("channel", provenance.channel)
            .put("algorithmVersion", provenance.algorithmVersion)
        if (includeVin) provenance.vehicleVin?.let { provenanceJson.put("vehicleVin", it) }
        provenance.ecuIdentity?.let { provenanceJson.put("ecuIdentity", it) }
        provenance.ecuSoftwareVersion?.let { provenanceJson.put("ecuSoftwareVersion", it) }
        val config = JSONObject()
        provenance.captureConfiguration.toSortedMap().forEach { (key, value) -> config.put(key, value) }
        provenanceJson.put("captureConfiguration", config)

        val history = JSONArray()
        entry.verificationHistory.forEach { record ->
            val refs = JSONArray()
            record.evidenceReferences.forEach { refs.put(it) }
            history.put(
                JSONObject()
                    .put("timestampEpochMillis", record.timestampEpochMillis)
                    .put("status", record.status.name)
                    .put("actor", record.actor)
                    .put("note", record.note)
                    .put("evidenceReferences", refs)
            )
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("schemaVersion", SCHEMA_VERSION)
            .put("eventId", entry.id)
            .put("rawCaptureSha256", entry.rawCaptureSha256)
            .put("rawCaptureJson", entry.rawCaptureJson)
            .put("provenance", provenanceJson)
            .put("verificationHistory", history)
            .toString()
    }

    fun import(archiveJson: String): CanEventLibraryEntry {
        val root = JSONObject(archiveJson)
        require(root.optString("format") == FORMAT) { "unsupported event archive format" }
        require(root.optInt("schemaVersion", -1) == SCHEMA_VERSION) { "unsupported event archive schema version" }
        val rawCapture = root.getString("rawCaptureJson")
        CanCaptureJson.decode(rawCapture)
        val expectedHash = root.getString("rawCaptureSha256")
        require(expectedHash.matches(Regex("[0-9a-f]{64}"))) { "invalid capture SHA-256 format" }
        require(expectedHash == CanEventLibraryEntry.sha256(rawCapture)) { "raw capture SHA-256 mismatch" }

        val p = root.getJSONObject("provenance")
        val configJson = p.getJSONObject("captureConfiguration")
        val config = buildMap {
            val keys = configJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                put(key, configJson.getString(key))
            }
        }
        val provenance = CanEventProvenance(
            vehiclePlatform = p.getString("vehiclePlatform"),
            vehicleVin = p.optString("vehicleVin").takeIf { it.isNotBlank() },
            ecuIdentity = p.optString("ecuIdentity").takeIf { it.isNotBlank() },
            ecuSoftwareVersion = p.optString("ecuSoftwareVersion").takeIf { it.isNotBlank() },
            adapterFirmware = p.getString("adapterFirmware"),
            transport = p.getString("transport"),
            bitrate = p.getInt("bitrate"),
            channel = p.getString("channel"),
            captureConfiguration = config,
            algorithmVersion = p.getString("algorithmVersion"),
        )
        val historyJson = root.getJSONArray("verificationHistory")
        val history = buildList(historyJson.length()) {
            for (index in 0 until historyJson.length()) {
                val item = historyJson.getJSONObject(index)
                val refs = item.getJSONArray("evidenceReferences")
                add(
                    CanEventVerificationRecord(
                        timestampEpochMillis = item.getLong("timestampEpochMillis"),
                        status = CanEventVerificationStatus.valueOf(item.getString("status")),
                        actor = item.getString("actor"),
                        note = item.getString("note"),
                        evidenceReferences = buildList(refs.length()) {
                            for (refIndex in 0 until refs.length()) add(refs.getString(refIndex))
                        },
                    )
                )
            }
        }
        val entry = CanEventLibraryEntry(root.getString("eventId"), rawCapture, provenance, history)
        add(entry)
        return entry
    }

    companion object {
        const val FORMAT = "autodiag-can-event-library"
        const val SCHEMA_VERSION = 1
    }
}
