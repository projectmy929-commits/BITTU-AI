package com.bittu.ai

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Safe local file preview. Files are read from the URI granted by the calling app;
 * content is not uploaded or added to BITTU memory.
 */
class BittuFilePreviewActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        val mime = uri?.let { contentResolver.getType(it) }.orEmpty()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 28, 28, 28)
        }
        root.addView(TextView(this).apply {
            text = "BITTU · File Preview"
            textSize = 22f
        })
        root.addView(TextView(this).apply {
            text = uri?.lastPathSegment ?: "No file selected"
            textSize = 13f
            setPadding(0, 10, 0, 16)
        })
        when {
            uri == null -> root.addView(TextView(this).apply { text = "File URI nahi mila." })
            mime.startsWith("image/") -> {
                val image = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
                runCatching { contentResolver.openInputStream(uri)?.use { image.setImageBitmap(BitmapFactory.decodeStream(it)) } }
                root.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
            }
            mime.startsWith("text/") || mime == "application/json" -> {
                val body = runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(200_000) }
                }.getOrNull() ?: "Is file ka text preview available nahi hai."
                root.addView(ScrollView(this).apply {
                    addView(TextView(this@BittuFilePreviewActivity).apply {
                        text = body
                        textSize = 14f
                        setTextIsSelectable(true)
                    })
                }, LinearLayout.LayoutParams(-1, 0, 1f))
            }
            else -> root.addView(TextView(this).apply {
                text = "Is file type ka preview yahan available nahi hai. Aap ise compatible app mein khol sakte hain."
            })
        }
        root.addView(Button(this).apply {
            text = "Open with another app"
            setOnClickListener {
                if (uri != null) runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime.ifBlank { "*/*" })
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }.onFailure { Toast.makeText(this@BittuFilePreviewActivity, "Compatible app nahi mila.", Toast.LENGTH_SHORT).show() }
            }
        })
        setContentView(root)
    }
}

/** Local image hand-off screen; original file is never overwritten. */
class BittuImageEditActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 24, 24, 24)
        }
        root.addView(TextView(this).apply { text = "BITTU · Image Studio"; textSize = 22f })
        val image = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        if (uri != null) runCatching {
            contentResolver.openInputStream(uri)?.use { image.setImageBitmap(BitmapFactory.decodeStream(it)) }
        }
        root.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply {
            text = "Original image safe rahegi. Abhi yahan preview aur share available hai; destructive edits nahi kiye jaate."
            textSize = 13f
        })
        root.addView(Button(this).apply {
            text = "Share image"
            isEnabled = uri != null
            setOnClickListener {
                uri?.let {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = contentResolver.getType(it) ?: "image/*"
                        putExtra(Intent.EXTRA_STREAM, it)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share image"))
                }
            }
        })
        setContentView(root)
    }
}

/** Android ACTION_PROCESS_TEXT integration with local copy/share utilities. */
class BittuTextProcessorActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: "").toString()
        val result = android.widget.EditText(this).apply {
            setText(source)
            minLines = 5
            textSize = 16f
            setPadding(18, 18, 18, 18)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            addView(TextView(this@BittuTextProcessorActivity).apply {
                text = "BITTU · Text Tools"
                textSize = 22f
            })
            addView(result, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        fun action(label: String, transform: (String) -> String) {
            root.addView(Button(this).apply {
                text = label
                setOnClickListener { result.setText(transform(result.text.toString())) }
            })
        }
        action("Clean extra spaces") { it.trim().replace(Regex("\\s+"), " ") }
        action("UPPERCASE") { it.uppercase() }
        action("lowercase") { it.lowercase() }
        root.addView(Button(this).apply {
            text = "Copy text"
            setOnClickListener {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("BITTU text", result.text))
                Toast.makeText(this@BittuTextProcessorActivity, "Copied", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(Button(this).apply {
            text = "Share text"
            setOnClickListener {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, result.text.toString())
                }, "Share text"))
            }
        })
        setContentView(root)
    }
}

/** Simple home-screen widget that opens BITTU directly. */
class BittuWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val open = PendingIntent.getActivity(
                context, id, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_bittu).apply {
                setOnClickPendingIntent(R.id.bittu_widget_root, open)
            }
            manager.updateAppWidget(id, views)
        }
    }
}

/** Internal mute-state event receiver; it does not expose a public broadcast API. */
class BittuMuteStateReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.bittu.ai.ACTION_MUTE_STATE_CHANGED") return
        context.getSharedPreferences("bittu_audio", Context.MODE_PRIVATE)
            .edit().putBoolean("muted", intent.getBooleanExtra("muted", false)).apply()
    }
}
