package com.vagabundogames.editor.storage

import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.AudioClip
import com.vagabundogames.editor.core.model.ColorAdjust
import com.vagabundogames.editor.core.model.FilterType
import com.vagabundogames.editor.core.model.FitMode
import com.vagabundogames.editor.core.model.Keyframe
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.TextItem
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.Transition
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.model.VideoClip
import org.json.JSONArray
import org.json.JSONObject

/** Serialização do projeto em JSON versionado (tolerante a campos ausentes). */
object ProjectJson {
    private const val VERSION = 1

    fun encode(p: Project): String = JSONObject().apply {
        put("v", VERSION)
        put("id", p.id)
        put("name", p.name)
        put("aspect", p.aspect.name)
        put("createdAt", p.createdAt)
        put("updatedAt", p.updatedAt)
        put("musicLoop", p.musicLoop)
        put("clips", JSONArray().apply { p.clips.forEach { put(clip(it)) } })
        put("music", JSONArray().apply { p.music.forEach { put(audio(it)) } })
        put("texts", JSONArray().apply { p.texts.forEach { put(text(it)) } })
    }.toString()

    fun decode(json: String): Project {
        val o = JSONObject(json)
        return Project(
            id = o.getString("id"),
            name = o.optString("name", "Projeto"),
            aspect = enumOr(o.optString("aspect"), AspectRatio.R16_9),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt"),
            musicLoop = o.optBoolean("musicLoop", false),
            clips = o.optJSONArray("clips").objects().map(::readClip),
            music = o.optJSONArray("music").objects().map(::readAudio),
            texts = o.optJSONArray("texts").objects().map(::readText),
        )
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    private fun transform(t: Transform) = JSONObject().apply {
        put("s", t.scale.toDouble()); put("x", t.offsetX.toDouble()); put("y", t.offsetY.toDouble()); put("r", t.rotation.toDouble())
    }

    private fun readTransform(o: JSONObject?): Transform = if (o == null) Transform() else Transform(
        scale = o.optDouble("s", 1.0).toFloat(),
        offsetX = o.optDouble("x", 0.0).toFloat(),
        offsetY = o.optDouble("y", 0.0).toFloat(),
        rotation = o.optDouble("r", 0.0).toFloat(),
    )

    private fun clip(c: VideoClip) = JSONObject().apply {
        put("id", c.id); put("uri", c.uri); put("type", c.type.name); put("name", c.name)
        put("src", c.sourceDurationUs); put("w", c.width); put("h", c.height); put("audio", c.hasAudio)
        put("ts", c.trimStartUs); put("te", c.trimEndUs); put("speed", c.speed.toDouble())
        put("vol", c.volume.toDouble()); put("muted", c.muted)
        put("color", JSONObject().apply {
            put("b", c.color.brightness.toDouble()); put("c", c.color.contrast.toDouble())
            put("s", c.color.saturation.toDouble()); put("h", c.color.hue.toDouble()); put("l", c.color.lightness.toDouble())
        })
        put("filter", c.filter.name); put("fi", c.filterIntensity.toDouble()); put("fit", c.fit.name)
        put("tf", transform(c.transform))
        put("kf", JSONArray().apply {
            c.keyframes.forEach { k -> put(JSONObject().apply { put("t", k.timeUs); put("tf", transform(k.transform)) }) }
        })
        put("tr", JSONObject().apply { put("type", c.transitionOut.type.name); put("d", c.transitionOut.durationUs) })
        c.proxyPath?.let { put("proxy", it) }
    }

    private fun readClip(o: JSONObject): VideoClip {
        val col = o.optJSONObject("color")
        val tr = o.optJSONObject("tr")
        val src = o.optLong("src", 1_000_000L)
        return VideoClip(
            id = o.getString("id"),
            uri = o.getString("uri"),
            type = enumOr(o.optString("type"), MediaType.VIDEO),
            name = o.optString("name", ""),
            sourceDurationUs = src,
            width = o.optInt("w"),
            height = o.optInt("h"),
            hasAudio = o.optBoolean("audio", true),
            trimStartUs = o.optLong("ts", 0L),
            trimEndUs = o.optLong("te", src),
            speed = o.optDouble("speed", 1.0).toFloat(),
            volume = o.optDouble("vol", 1.0).toFloat(),
            muted = o.optBoolean("muted", false),
            color = if (col == null) ColorAdjust() else ColorAdjust(
                brightness = col.optDouble("b", 0.0).toFloat(),
                contrast = col.optDouble("c", 0.0).toFloat(),
                saturation = col.optDouble("s", 0.0).toFloat(),
                hue = col.optDouble("h", 0.0).toFloat(),
                lightness = col.optDouble("l", 0.0).toFloat(),
            ),
            filter = enumOr(o.optString("filter"), FilterType.NONE),
            filterIntensity = o.optDouble("fi", 1.0).toFloat(),
            fit = enumOr(o.optString("fit"), FitMode.FIT),
            transform = readTransform(o.optJSONObject("tf")),
            keyframes = o.optJSONArray("kf").objects().map { Keyframe(it.optLong("t"), readTransform(it.optJSONObject("tf"))) },
            transitionOut = if (tr == null) Transition() else Transition(
                enumOr(tr.optString("type"), TransitionType.NONE), tr.optLong("d", 600_000L),
            ),
            proxyPath = if (o.has("proxy")) o.optString("proxy") else null,
        )
    }

    private fun audio(a: AudioClip) = JSONObject().apply {
        put("id", a.id); put("uri", a.uri); put("name", a.name); put("src", a.sourceDurationUs)
        put("ts", a.trimStartUs); put("te", a.trimEndUs); put("vol", a.volume.toDouble())
    }

    private fun readAudio(o: JSONObject): AudioClip {
        val src = o.optLong("src", 1_000_000L)
        return AudioClip(
            id = o.getString("id"), uri = o.getString("uri"), name = o.optString("name", "Áudio"),
            sourceDurationUs = src, trimStartUs = o.optLong("ts", 0L), trimEndUs = o.optLong("te", src),
            volume = o.optDouble("vol", 1.0).toFloat(),
        )
    }

    private fun text(t: TextItem) = JSONObject().apply {
        put("id", t.id); put("text", t.text); put("s", t.startUs); put("e", t.endUs)
        put("x", t.x.toDouble()); put("y", t.y.toDouble()); put("size", t.size.toDouble())
        put("color", t.color); put("bg", t.background); put("bold", t.bold); put("fade", t.fade); put("sub", t.isSubtitle)
    }

    private fun readText(o: JSONObject) = TextItem(
        id = o.getString("id"), text = o.optString("text"), startUs = o.optLong("s"), endUs = o.optLong("e"),
        x = o.optDouble("x", 0.5).toFloat(), y = o.optDouble("y", 0.5).toFloat(),
        size = o.optDouble("size", 0.06).toFloat(), color = o.optInt("color", -1),
        background = o.optBoolean("bg"), bold = o.optBoolean("bold", true), fade = o.optBoolean("fade", true),
        isSubtitle = o.optBoolean("sub"),
    )
}
