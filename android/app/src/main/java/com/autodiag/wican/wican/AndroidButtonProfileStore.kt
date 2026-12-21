package com.autodiag.wican.wican

import android.content.Context
import android.util.AtomicFile
import com.autodiag.core.buttons.ButtonProfileCodec
import com.autodiag.core.buttons.ProgrammableButtonProfile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

sealed interface ButtonProfileLoadResult {
    data class Loaded(val profile: ProgrammableButtonProfile, val sha256: String) : ButtonProfileLoadResult
    data object Missing : ButtonProfileLoadResult
    data class Corrupt(val reason: String) : ButtonProfileLoadResult
    data class Unsupported(val schemaVersion: Int) : ButtonProfileLoadResult
}

/**
 * Atomic per-profile storage. Corrupt or unsupported files are reported explicitly;
 * they are never replaced with an empty profile or silently discarded.
 */
class AndroidButtonProfileStore(context: Context) {
    private val directory = File(context.applicationContext.filesDir, "button-profiles-v1").apply {
        check(exists() || mkdirs()) { "PROFILE_DIRECTORY_CREATE_FAILED" }
    }

    @Synchronized
    fun save(profile: ProgrammableButtonProfile): String {
        val canonical = ButtonProfileCodec.encode(profile)
        val hash = sha256(canonical)
        val envelope = JSONObject()
            .put("storageSchemaVersion", STORAGE_SCHEMA_VERSION)
            .put("profileJson", canonical)
            .put("sha256", hash)
        val atomic = atomicFile(profile.profileId)
        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomic.startWrite()
            stream.write(envelope.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
            stream = null
        } catch (error: Exception) {
            stream?.let(atomic::failWrite)
            throw IllegalStateException("PROFILE_ATOMIC_WRITE_FAILED", error)
        }

        return when (val loaded = load(profile.profileId)) {
            is ButtonProfileLoadResult.Loaded -> {
                check(loaded.sha256 == hash && loaded.profile == profile) { "PROFILE_READBACK_MISMATCH" }
                hash
            }
            else -> throw IllegalStateException("PROFILE_READBACK_FAILED:" + loaded)
        }
    }

    @Synchronized
    fun load(profileId: String): ButtonProfileLoadResult {
        require(profileId.isNotBlank())
        val atomic = atomicFile(profileId)
        val content = try {
            atomic.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: FileNotFoundException) {
            return ButtonProfileLoadResult.Missing
        } catch (error: Exception) {
            return ButtonProfileLoadResult.Corrupt("PROFILE_READ_FAILED:" + error.javaClass.simpleName)
        }

        return try {
            val root = JSONObject(content)
            val version = root.getInt("storageSchemaVersion")
            if (version != STORAGE_SCHEMA_VERSION) return ButtonProfileLoadResult.Unsupported(version)
            val profileJson = root.getString("profileJson")
            val expectedHash = root.getString("sha256")
            if (!ButtonProfileCodec.verifyReadBack(expectedHash, profileJson)) {
                return ButtonProfileLoadResult.Corrupt("PROFILE_HASH_MISMATCH")
            }
            val profile = ButtonProfileCodec.decode(profileJson)
            if (profile.profileId != profileId) {
                return ButtonProfileLoadResult.Corrupt("PROFILE_ID_MISMATCH")
            }
            ButtonProfileLoadResult.Loaded(profile, expectedHash)
        } catch (error: Exception) {
            ButtonProfileLoadResult.Corrupt("PROFILE_DECODE_FAILED:" + error.javaClass.simpleName)
        }
    }

    @Synchronized
    fun delete(profileId: String) {
        require(profileId.isNotBlank())
        atomicFile(profileId).delete()
    }

    private fun atomicFile(profileId: String): AtomicFile {
        val name = "profile-" + sha256(profileId).take(32) + ".json"
        return AtomicFile(File(directory, name))
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val STORAGE_SCHEMA_VERSION = 1
    }
}
