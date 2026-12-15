package org.justalk.kotlin.demo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import org.justalk.kotlin.stdlib.media.sensitive.SensitiveConfig
import org.justalk.kotlin.stdlib.media.sensitive.SensitiveDetector
import org.justalk.kotlin.stdlib.media.sensitive.SensitiveLogSink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class SensitiveDemoActivity : AppCompatActivity() {
    private lateinit var uriInput: EditText
    private lateinit var tasks: LinearLayout
    private val pickMedia = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) uriInput.setText(uri.toString())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding * 2, padding, padding)
        }
        panel.addView(TextView(this).apply {
            text = "本地图片与视频检测"
            textSize = 24f
        })
        panel.addView(Button(this).apply {
            text = "选择图片"
            setOnClickListener { pickMedia.launch("image/*") }
        })
        panel.addView(Button(this).apply {
            text = "选择视频"
            setOnClickListener { pickMedia.launch("video/*") }
        })
        uriInput = EditText(this).apply {
            hint = "file:// 或 content://"
            setText(Uri.fromFile(File(filesDir, "rgb.png")).toString())
        }
        panel.addView(uriInput)
        panel.addView(Button(this).apply {
            text = "检测图片"
            setOnClickListener { detect(Uri.parse(uriInput.text.toString()), video = false) }
        })
        panel.addView(Button(this).apply {
            text = "检测视频"
            setOnClickListener { detect(Uri.parse(uriInput.text.toString()), video = true) }
        })
        panel.addView(TextView(this).apply {
            text = if (SensitiveDetector.isSupported()) {
                "XS 模型路径为应用私有目录 files/xs.onnx"
            } else {
                "检测需要 API 26+、ARM64 进程和 ONNX Runtime"
            }
        })
        tasks = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(tasks)
        setContentView(ScrollView(this).apply { addView(panel) })
    }

    private fun detect(uri: Uri, video: Boolean) {
        val taskId = tasks.childCount + 1
        val label = "#$taskId ${if (video) "视频" else "图片"}  $uri"
        val output = TextView(this).apply {
            text = "$label\n等待或检测中…"
            setTextIsSelectable(true)
        }
        val cancel = Button(this).apply {
            text = "取消"
            contentDescription = "取消任务 $taskId"
        }
        tasks.addView(LinearLayout(this).apply {
            addView(output, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(cancel)
        }, 0)

        val start = SystemClock.elapsedRealtime()
        fun showResult(status: String) {
            output.text = "$label\n$status\n耗时 ${SystemClock.elapsedRealtime() - start} ms"
            cancel.visibility = View.GONE
            cancel.setOnClickListener(null)
        }

        val job = lifecycleScope.launch {
            val status = try {
                withContext(Dispatchers.IO) {
                    initializeDetector(applicationContext, intent)
                }
                val result = if (video) {
                    SensitiveDetector.isSensitiveVideo(uri)
                } else {
                    SensitiveDetector.isSensitiveImage(uri)
                }
                "检测结果 $result"
            } catch (e: CancellationException) {
                showResult("已取消")
                throw e
            } catch (e: Exception) {
                "检测失败 $e"
            }
            showResult(status)
        }
        cancel.setOnClickListener { job.cancel() }
    }

    private companion object {
        const val XS_SHA256 = "8c28c49d9075f3ad15ebdc2961f02d5b3f99be944815b848b49c9f0e6f3fb689"
        val defaults = SensitiveConfig()
        var initialized = false

        @Synchronized
        fun initializeDetector(context: Context, intent: Intent) {
            if (initialized) return
            check(SensitiveDetector.isSupported()) { "当前设备或宿主未提供审查所需的 ONNX Runtime" }
            val model = File(context.filesDir, "xs.onnx")
            val source = if (model.exists()) model else {
                // An interrupted copy must not leave a partial model at the final path.
                val temp = File(context.filesDir, "xs.onnx.tmp")
                context.assets.open(model.name).use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                temp
            }
            val digest = MessageDigest.getInstance("SHA-256")
            source.inputStream().use { stream ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            check(hash == XS_SHA256) { "XS 模型 SHA-256 校验失败" }
            if (source != model) check(source.renameTo(model)) { "XS 模型保存失败" }
            val config = SensitiveConfig(
                nsfwThreshold = intent.getFloatExtra("nsfwThreshold", defaults.nsfwThreshold),
                nsflThreshold = intent.getFloatExtra("nsflThreshold", defaults.nsflThreshold),
                maxVideoSamples = intent.getIntExtra("maxVideoSamples", defaults.maxVideoSamples),
            )
            val logMode = intent.getStringExtra("logMode")
            val logSink = if (logMode == "off") null else SensitiveLogSink { priority, tag, message, throwable ->
                val detail = if (throwable == null) message else "$message\n${Log.getStackTraceString(throwable)}"
                Log.println(priority, tag, detail)
                if (logMode == "throw") error("Demo logSink failure")
            }
            SensitiveDetector.initialize(model.absolutePath, config, logSink)
            initialized = true
        }
    }
}
