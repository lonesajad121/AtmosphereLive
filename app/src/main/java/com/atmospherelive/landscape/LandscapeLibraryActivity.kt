package com.atmospherelive.landscape

import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LandscapeLibraryActivity : ComponentActivity() {

    private lateinit var manager: LandscapeLibraryManager
    private lateinit var statusText: TextView
    private lateinit var errorText: TextView
    private lateinit var categoriesContainer: LinearLayout

    private val pickFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            manager.persistTreeUri(uri)
            refreshLibrary()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = LandscapeLibraryManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }

        val title = TextView(this).apply {
            text = "Landscape Library"
            textSize = 20f
        }
        statusText = TextView(this).apply { textSize = 13f }
        errorText = TextView(this).apply { textSize = 13f }

        val buttonRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val selectFolderBtn = Button(this).apply {
            text = "Select Folder"
            setOnClickListener { pickFolderLauncher.launch(null) }
        }
        val refreshBtn = Button(this).apply {
            text = "Refresh Library"
            setOnClickListener { refreshLibrary() }
        }
        val clearBtn = Button(this).apply {
            text = "Auto (Match Weather)"
            setOnClickListener {
                manager.setActiveLandscapeId(null)
                refreshLibrary()
            }
        }
        buttonRow.addView(selectFolderBtn)
        buttonRow.addView(refreshBtn)
        buttonRow.addView(clearBtn)

        categoriesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(categoriesContainer)
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(errorText)
        root.addView(buttonRow)
        root.addView(scroll)
        setContentView(root)

        refreshLibrary()
    }

    private fun refreshLibrary() {
        lifecycleScope.launch {
            val state = manager.refreshLibrary()
            statusText.text = if (state.hasExternalPermission) {
                "External SAF folder connected"
            } else {
                "Using built-in WebP landscapes (no external folder selected)"
            }
            errorText.text = state.lastError ?: ""
            renderCategories(state)
        }
    }

    private fun renderCategories(state: LandscapeLibraryState) {
        categoriesContainer.removeAllViews()
        for (cat in LandscapeCategory.entries) {
            val items = state.itemsByCategory[cat].orEmpty()
            val header = TextView(this).apply {
                text = "${cat.folderName} (${items.size})"
                textSize = 16f
                setPadding(0, 24, 0, 8)
            }
            categoriesContainer.addView(header)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (item in items) {
                val thumb = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(180, 240).apply { setMargins(0, 0, 12, 0) }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setOnClickListener { showPreviewDialog(item, item.id == state.activeLandscapeId) }
                }
                row.addView(thumb)
                lifecycleScope.launch {
                    val bmp: Bitmap? = withContext(Dispatchers.IO) { manager.loadBitmap(item, maxDim = 256) }
                    if (bmp != null) thumb.setImageBitmap(bmp)
                }
            }
            categoriesContainer.addView(row)
        }
    }

    private fun showPreviewDialog(item: LandscapeItem, isActive: Boolean) {
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { manager.loadBitmap(item, maxDim = 1080) }
            if (bmp != null) imageView.setImageBitmap(bmp)
        }
        AlertDialog.Builder(this)
            .setTitle("${item.category.folderName}: ${item.name}")
            .setView(imageView)
            .setPositiveButton(if (isActive) "Active" else "Set Active") { _, _ ->
                manager.setActiveLandscapeId(item.id)
                refreshLibrary()
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
