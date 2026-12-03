package com.srgcsvpro.universal

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var root: DocumentFile? = null
    private val pickTree = 501

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22,28,22,28) }
        scroll.addView(page)
        setContentView(scroll)
        page.addView(TextView(this).apply { text = "SRG TO CSV PRO – UNIVERSAL"; textSize = 23f; gravity = Gravity.CENTER; setPadding(0,12,0,20) })
        page.addView(TextView(this).apply { text = "مدير الملفات والأرشيف والتحويل"; textSize = 16f; gravity = Gravity.CENTER; setPadding(0,0,0,18) })
        addButton(page, "اختيار مجلد الهاتف وفحص ملفاته") { chooseFolder() }
        addButton(page, "تحديث قائمة الملفات") { scan() }
        addButton(page, "ضغط الملفات المحددة إلى ZIP") { zipSelected() }
        addButton(page, "فتح محوّل SRG إلى CSV") { openConverter() }
        status = TextView(this).apply { text = "اختر مجلداً للسماح للتطبيق بعرض ملفاته."; textSize = 14f; setPadding(4,18,4,12) }
        page.addView(status)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } })
    }

    private fun chooseFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(intent, pickTree)
    }

    @Deprecated("Deprecated by platform API but compatible with older Android versions")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickTree && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.takePersistableUriPermission(uri, flags)
            root = DocumentFile.fromTreeUri(this, uri)
            scan()
        }
    }

    private fun scan() {
        list.removeAllViews()
        val folder = root
        if (folder == null) { status.text = "يجب اختيار مجلد أولاً."; return }
        val files = mutableListOf<DocumentFile>()
        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 8) return
            dir.listFiles().forEach { f ->
                if (f.isDirectory) walk(f, depth + 1) else files.add(f)
            }
        }
        walk(folder, 0)
        files.forEach { f ->
            val cb = CheckBox(this).apply {
                text = "${f.name ?: "ملف"}  •  ${f.type ?: "نوع غير معروف"}"
                tag = f.uri
            }
            list.addView(cb)
        }
        status.text = "تم العثور على ${files.size} ملفاً ضمن المجلدات المسموح بها."
    }

    private fun zipSelected() {
        val selected = (0 until list.childCount).mapNotNull { list.getChildAt(it) as? CheckBox }.filter { it.isChecked }
        if (selected.isEmpty()) { status.text = "حدد الملفات التي تريد ضغطها أولاً."; return }
        val out = File(getExternalFilesDir(null), "SRG-Selected-Files.zip")
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(out))).use { zip ->
                selected.forEach { item ->
                    val uri = item.tag as Uri
                    val name = item.text.toString().substringBefore("  •  ").replace("/", "_")
                    contentResolver.openInputStream(uri)?.use { input ->
                        zip.putNextEntry(ZipEntry(name))
                        input.copyTo(zip)
                        zip.closeEntry()
                    }
                }
            }
            status.text = "تم إنشاء الأرشيف: ${out.absolutePath}"
        } catch (e: Exception) {
            status.text = "تعذر ضغط الملفات: ${e.localizedMessage}"
        }
    }

    private fun openConverter() {
        val intent = Intent(this, ConverterActivity::class.java)
        startActivity(intent)
    }
}
