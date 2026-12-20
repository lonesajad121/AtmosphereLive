package com.atmospherelive.landscape

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

enum class LandscapeCategory(val folderName: String) {
    DAY("Day"),
    FOG("Fog"),
    NIGHT("Night"),
    RAIN("Rain"),
    SNOW("Snow"),
    SUNRISE("Sunrise"),
    SUNSET("Sunset");

    companion object {
        fun fromFolderName(name: String): LandscapeCategory? =
            entries.firstOrNull { it.folderName.equals(name.trim(), ignoreCase = true) }
    }
}

data class LandscapeItem(
    val id: String,
    val name: String,
    val category: LandscapeCategory,
    val assetPath: String? = null,
    val maskAssetPath: String? = null,
    val contentUri: String? = null,
    val lastModified: Long = 0L,
    val sizeBytes: Long = 0L
) {
    val isExternal: Boolean get() = contentUri != null
    val hasSkyMask: Boolean get() = maskAssetPath != null
}

data class LandscapeLibraryState(
    val itemsByCategory: Map<LandscapeCategory, List<LandscapeItem>> = emptyMap(),
    val hasExternalPermission: Boolean = false,
    val externalRootUri: String? = null,
    val activeLandscapeId: String? = null,
    val lastError: String? = null
)

class LandscapeLibraryManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getPersistedTreeUri(): Uri? =
        prefs.getString(KEY_TREE_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun persistTreeUri(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist SAF permission: ${e.message}")
        }
    }

    fun getActiveLandscapeId(): String? = prefs.getString(KEY_ACTIVE_ID, null)

    fun setActiveLandscapeId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_ID, id).apply()
    }

    data class DecodedLandscape(
        val id: String?,
        val bitmap: Bitmap?,
        val maskBitmap: Bitmap?
    )

    suspend fun decodeActiveLandscapeBitmap(maxDim: Int = 1440): Bitmap? {
        return decodeLandscapeForWeather(
            weather = com.atmospherelive.weather.WeatherData(),
            phase = com.atmospherelive.render.DayPhase.AFTERNOON,
            maxDim = maxDim
        ).bitmap
    }

    suspend fun decodeLandscapeForWeather(
        weather: com.atmospherelive.weather.WeatherData,
        phase: com.atmospherelive.render.DayPhase,
        maxDim: Int = 1440
    ): DecodedLandscape {
        val state = refreshLibrary()
        val item = resolveActiveLandscapeItem(state, weather, phase)
        if (item == null) {
            Log.w(TAG, "No landscape available; falling back to procedural")
            return DecodedLandscape(null, null, null)
        }
        Log.d(TAG, "Resolved landscape id=${item.id} cat=${item.category.folderName} hasMask=${item.hasSkyMask}")
        val bmp = withContext(Dispatchers.IO) { loadBitmap(item, maxDim = maxDim) }
        val maskBmp = if (item.maskAssetPath != null) {
            withContext(Dispatchers.IO) { loadAssetBitmap(item.maskAssetPath, maxDim = maxDim) }
        } else {
            null
        }
        return DecodedLandscape(item.id, bmp, maskBmp)
    }

    suspend fun loadActiveLandscapeBitmap(
        renderer: com.atmospherelive.render.HimalayanGlRenderer,
        maxDim: Int = 1440
    ) {
        val activeId = getActiveLandscapeId()
        if (activeId == null) {
            renderer.setCustomLandscapeBitmap(null)
            return
        }
        val state = refreshLibrary()
        val item = state.itemsByCategory.values.flatten().firstOrNull { it.id == activeId }
        if (item == null) {
            renderer.setCustomLandscapeBitmap(null)
            return
        }
        val bmp = withContext(Dispatchers.IO) { loadBitmap(item, maxDim = maxDim) }
        renderer.setCustomLandscapeBitmap(bmp)
    }

    suspend fun refreshLibrary(): LandscapeLibraryState = withContext(Dispatchers.IO) {
        val result = LandscapeCategory.entries.associateWith { mutableListOf<LandscapeItem>() }
        var error: String? = null
        var hasPermission = false
        val treeUri = getPersistedTreeUri()

        // 1. Built-in WebP assets
        for (cat in LandscapeCategory.entries) {
            val assetDir = "landscapes/${cat.folderName}"
            val maskDir = "$assetDir/masks"
            val files = runCatching { context.assets.list(assetDir) }.getOrNull() ?: emptyArray()
            val maskFiles = runCatching { context.assets.list(maskDir) }.getOrNull()?.toSet() ?: emptySet()
            for (fname in files.sorted()) {
                if (!isSupportedImageName(fname)) continue
                val path = "$assetDir/$fname"
                val base = fname.substringBeforeLast('.')
                val maskName = "${base}_mask.webp"
                val maskPath = if (maskName in maskFiles) "$maskDir/$maskName" else null
                result[cat]?.add(
                    LandscapeItem(
                        id = "asset:$path",
                        name = fname,
                        category = cat,
                        assetPath = path,
                        maskAssetPath = maskPath
                    )
                )
            }
        }

        // 2. External SAF directory
        if (treeUri != null) {
            val hasPersisted = context.contentResolver.persistedUriPermissions.any {
                it.uri == treeUri && it.isReadPermission
            }
            if (!hasPersisted) {
                error = "External folder permission was revoked. Please re-select AtmosphereLive_Landscapes."
            } else {
                val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                if (rootDoc == null || !rootDoc.exists() || !rootDoc.isDirectory) {
                    error = "Selected AtmosphereLive_Landscapes folder is missing or inaccessible."
                } else {
                    hasPermission = true
                    for (child in rootDoc.listFiles()) {
                        if (!child.isDirectory) continue
                        val cat = LandscapeCategory.fromFolderName(child.name ?: "") ?: continue
                        for (fileDoc in child.listFiles()) {
                            val fname = fileDoc.name ?: continue
                            if (!fileDoc.isFile || !isSupportedImageName(fname)) continue
                            result[cat]?.add(
                                LandscapeItem(
                                    id = "saf:${fileDoc.uri}",
                                    name = fname,
                                    category = cat,
                                    contentUri = fileDoc.uri.toString(),
                                    lastModified = fileDoc.lastModified(),
                                    sizeBytes = fileDoc.length()
                                )
                            )
                        }
                    }
                }
            }
        }

        LandscapeLibraryState(
            itemsByCategory = result.mapValues { it.value.toList() },
            hasExternalPermission = hasPermission,
            externalRootUri = treeUri?.toString(),
            activeLandscapeId = getActiveLandscapeId(),
            lastError = error
        )
    }

    fun loadBitmap(item: LandscapeItem, maxDim: Int = 1440): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(item)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openStream(item)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode landscape ${item.name}: ${e.message}")
            null
        }
    }

    private fun loadAssetBitmap(assetPath: String, maxDim: Int = 1440): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode mask $assetPath: ${e.message}")
            null
        }
    }

    private fun openStream(item: LandscapeItem): InputStream? {
        return when {
            item.assetPath != null -> context.assets.open(item.assetPath)
            item.contentUri != null -> context.contentResolver.openInputStream(Uri.parse(item.contentUri))
            else -> null
        }
    }

    companion object {
        private const val TAG = "LandscapeLibrary"
        private const val PREFS_NAME = "landscape_library_prefs"
        private const val KEY_TREE_URI = "saf_tree_uri"
        private const val KEY_ACTIVE_ID = "active_landscape_id"
        private val SUPPORTED_EXTS = setOf("jpg", "jpeg", "png", "webp")

        fun selectCategoryForWeather(
            weather: com.atmospherelive.weather.WeatherData,
            phase: com.atmospherelive.render.DayPhase
        ): LandscapeCategory {
            return when (weather.condition) {
                com.atmospherelive.weather.WeatherCondition.SNOW,
                com.atmospherelive.weather.WeatherCondition.HEAVY_SNOW -> LandscapeCategory.SNOW
                com.atmospherelive.weather.WeatherCondition.RAIN,
                com.atmospherelive.weather.WeatherCondition.HEAVY_RAIN,
                com.atmospherelive.weather.WeatherCondition.THUNDERSTORM -> LandscapeCategory.RAIN
                com.atmospherelive.weather.WeatherCondition.FOG -> LandscapeCategory.FOG
                else -> when (phase) {
                    com.atmospherelive.render.DayPhase.NIGHT,
                    com.atmospherelive.render.DayPhase.TWILIGHT -> LandscapeCategory.NIGHT
                    com.atmospherelive.render.DayPhase.DAWN,
                    com.atmospherelive.render.DayPhase.SUNRISE -> LandscapeCategory.SUNRISE
                    com.atmospherelive.render.DayPhase.GOLDEN_HOUR,
                    com.atmospherelive.render.DayPhase.SUNSET -> LandscapeCategory.SUNSET
                    else -> if (weather.condition == com.atmospherelive.weather.WeatherCondition.CLOUDY &&
                        weather.cloudCoverPercent >= 80
                    ) {
                        LandscapeCategory.FOG
                    } else {
                        LandscapeCategory.DAY
                    }
                }
            }
        }

        fun resolveActiveLandscapeItem(
            state: LandscapeLibraryState,
            weather: com.atmospherelive.weather.WeatherData,
            phase: com.atmospherelive.render.DayPhase
        ): LandscapeItem? {
            val manualId = state.activeLandscapeId
            if (manualId != null) {
                val manualItem = state.itemsByCategory.values.flatten().firstOrNull { it.id == manualId }
                if (manualItem != null) return manualItem
            }
            val preferredCat = selectCategoryForWeather(weather, phase)
            return state.itemsByCategory[preferredCat]?.firstOrNull()
                ?: state.itemsByCategory[LandscapeCategory.DAY]?.firstOrNull()
                ?: state.itemsByCategory.values.flatten().firstOrNull()
        }

        fun isSupportedImageName(name: String): Boolean {
            val dot = name.lastIndexOf('.')
            if (dot < 0 || dot == name.length - 1) return false
            return name.substring(dot + 1).lowercase() in SUPPORTED_EXTS
        }

        fun computeInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
            var inSampleSize = 1
            if (height > reqHeight || width > reqWidth) {
                val halfHeight = height / 2
                val halfWidth = width / 2
                while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        fun diffLibraryItems(
            previous: List<LandscapeItem>,
            current: List<LandscapeItem>
        ): Triple<List<LandscapeItem>, List<LandscapeItem>, List<LandscapeItem>> {
            val prevIds = previous.associateBy { it.id }
            val currIds = current.associateBy { it.id }
            val added = current.filter { it.id !in prevIds }
            val removed = previous.filter { it.id !in currIds }
            val unchanged = current.filter { it.id in prevIds }
            return Triple(added, removed, unchanged)
        }
    }
}
