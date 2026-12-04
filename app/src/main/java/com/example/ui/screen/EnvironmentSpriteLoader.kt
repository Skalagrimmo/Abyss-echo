package com.example.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

data class AtlasSpriteFrame(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

data class EnvironmentSpriteAtlas(
    val image: ImageBitmap,
    val frames: Map<String, AtlasSpriteFrame>
)

data class EnvironmentSpriteBank(
    val electricCables: EnvironmentSpriteAtlas?
)

/**
 * Loads atlas images and their JSON frame maps once. Missing resources fail closed:
 * the renderer uses its original procedural wall pipes whenever an atlas or frame is unavailable.
 */
object EnvironmentSpriteCache {
    @Volatile
    private var cachedBank: EnvironmentSpriteBank? = null

    fun getOrLoad(context: Context): EnvironmentSpriteBank {
        cachedBank?.let { return it }
        synchronized(this) {
            cachedBank?.let { return it }
            val appContext = context.applicationContext
            val bank = EnvironmentSpriteBank(
                electricCables = loadAtlas(
                    context = appContext,
                    drawableName = "environment_electric_cables",
                    rawName = "environment_electric_cables"
                )
            )
            cachedBank = bank
            return bank
        }
    }

    private fun loadAtlas(
        context: Context,
        drawableName: String,
        rawName: String
    ): EnvironmentSpriteAtlas? {
        return try {
            val drawableId = context.resources.getIdentifier(
                drawableName,
                "drawable",
                context.packageName
            )
            val rawId = context.resources.getIdentifier(
                rawName,
                "raw",
                context.packageName
            )
            if (drawableId == 0 || rawId == 0) return null

            val options = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeResource(context.resources, drawableId, options)
                ?: return null

            val frames = context.resources.openRawResource(rawId).bufferedReader().use { reader ->
                parseFrames(reader.readText(), bitmap.width, bitmap.height)
            }
            if (frames.isEmpty()) {
                bitmap.recycle()
                return null
            }

            EnvironmentSpriteAtlas(
                image = bitmap.asImageBitmap(),
                frames = frames
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseFrames(
        jsonText: String,
        atlasWidth: Int,
        atlasHeight: Int
    ): Map<String, AtlasSpriteFrame> {
        val root = JSONObject(jsonText)
        val frameObject = root.optJSONObject("frames") ?: return emptyMap()
        val result = LinkedHashMap<String, AtlasSpriteFrame>()
        val keys = frameObject.keys()

        while (keys.hasNext()) {
            val key = keys.next()
            val frame = frameObject.optJSONObject(key)?.optJSONObject("frame") ?: continue
            val x = frame.optInt("x", -1)
            val y = frame.optInt("y", -1)
            val width = frame.optInt("w", 0)
            val height = frame.optInt("h", 0)

            if (x < 0 || y < 0 || width <= 0 || height <= 0) continue
            if (x + width > atlasWidth || y + height > atlasHeight) continue

            result[key] = AtlasSpriteFrame(x, y, width, height)
        }
        return result
    }
}
