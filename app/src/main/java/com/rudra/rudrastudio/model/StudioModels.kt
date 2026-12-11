package com.rudra.rudrastudio.model

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class ShotItem(
    val id: Int,
    val t0: Double,
    val t1: Double,
    val clip: Int,
    val label: String,
    val ramp: String,
    val trans: String,
    val vfx: String,
    val anim: String
)

data class StudioProject(
    val id: String,
    val title: String,
    val subtitle: String,
    val duration: Double,
    val fps: Int,
    val bpm: Double,
    val beats: List<Double>,
    val waveBars: List<Float>,
    val shots: List<ShotItem>,
    val videoUri: String?,
    val audioUri: String? = null,
    val audioTitle: String = "Master Audio Track",
    val lutPreset: String = "Original (Raw HD)",
    val exposure: Float = 0.5f,
    val contrast: Float = 0.5f,
    val saturation: Float = 0.5f,
    val volume: Float = 1.0f,
    val sourceDriveName: String? = null
)

data class DriveFileItem(
    val name: String,
    val uri: Uri,
    val mimeType: String,
    val sizeBytes: Long,
    val isZip: Boolean,
    val driveId: String = "",
    val isFolder: Boolean = false
)

object StudioParser {
    fun parseTimeline(
        id: String,
        jsonStr: String,
        videoUri: String?,
        audioUri: String? = null,
        sourceDriveName: String? = null
    ): StudioProject {
        val obj = JSONObject(jsonStr)
        val beatsArr = obj.optJSONArray("beats")
        val beats = buildList {
            if (beatsArr != null) {
                for (i in 0 until beatsArr.length()) add(beatsArr.optDouble(i, 0.0))
            }
        }
        val waveArr = obj.optJSONArray("wave_bars")
        val waves = buildList {
            if (waveArr != null) {
                for (i in 0 until waveArr.length()) add(waveArr.optDouble(i, 0.25).toFloat())
            }
        }
        val shotsArr = obj.optJSONArray("shots")
        val shots = buildList {
            if (shotsArr != null) {
                for (i in 0 until shotsArr.length()) {
                    val s = shotsArr.getJSONObject(i)
                    add(
                        ShotItem(
                            id = s.optInt("id", i + 1),
                            t0 = s.optDouble("t0", 0.0),
                            t1 = s.optDouble("t1", 1.0),
                            clip = s.optInt("clip", 0),
                            label = s.optString("label", "Shot ${i + 1}"),
                            ramp = s.optString("ramp", "linear_silk"),
                            trans = s.optString("trans", "none"),
                            vfx = s.optString("vfx", "none"),
                            anim = s.optString("anim", "none")
                        )
                    )
                }
            }
        }
        return StudioProject(
            id = id,
            title = obj.optString("title", "RUDRA STUDIO • PRO EDIT"),
            subtitle = obj.optString("subtitle", "1080p 60fps Master"),
            duration = obj.optDouble("duration", 15.0),
            fps = obj.optInt("fps", 60),
            bpm = obj.optDouble("bpm", 128.0),
            beats = beats,
            waveBars = waves,
            shots = shots,
            videoUri = videoUri,
            audioUri = audioUri,
            audioTitle = obj.optString("audio_title", "Master Audio Track"),
            lutPreset = obj.optString("lut_preset", "Original (Raw HD)"),
            exposure = obj.optDouble("exposure", 0.5).toFloat(),
            contrast = obj.optDouble("contrast", 0.5).toFloat(),
            saturation = obj.optDouble("saturation", 0.5).toFloat(),
            volume = obj.optDouble("volume", 1.0).toFloat(),
            sourceDriveName = sourceDriveName
        )
    }

    fun toJson(project: StudioProject): String {
        val obj = JSONObject()
        obj.put("title", project.title)
        obj.put("subtitle", project.subtitle)
        obj.put("duration", project.duration)
        obj.put("fps", project.fps)
        obj.put("bpm", project.bpm)
        obj.put("audio_title", project.audioTitle)
        obj.put("lut_preset", project.lutPreset)
        obj.put("exposure", project.exposure.toDouble())
        obj.put("contrast", project.contrast.toDouble())
        obj.put("saturation", project.saturation.toDouble())
        obj.put("volume", project.volume.toDouble())

        val beatsArr = JSONArray()
        project.beats.forEach { beatsArr.put(it) }
        obj.put("beats", beatsArr)

        val waveArr = JSONArray()
        project.waveBars.forEach { waveArr.put(it.toDouble()) }
        obj.put("wave_bars", waveArr)

        val shotsArr = JSONArray()
        project.shots.forEach { s ->
            val so = JSONObject()
            so.put("id", s.id)
            so.put("t0", s.t0)
            so.put("t1", s.t1)
            so.put("clip", s.clip)
            so.put("label", s.label)
            so.put("ramp", s.ramp)
            so.put("trans", s.trans)
            so.put("vfx", s.vfx)
            so.put("anim", s.anim)
            shotsArr.put(so)
        }
        obj.put("shots", shotsArr)
        return obj.toString(2)
    }
}
