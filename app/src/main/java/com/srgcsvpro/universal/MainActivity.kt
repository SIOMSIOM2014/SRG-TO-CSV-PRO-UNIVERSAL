package com.srgcsvpro.universal

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.documentfile.provider.DocumentFile
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.*
import java.util.zip.ZipInputStream

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var sourceRoot: DocumentFile? = null
    private var outputRoot: DocumentFile? = null
    private val checked = linkedSetOf<Uri>()
    private val pickSource = 501
    private val pickOutput = 502

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22,28,22,28) }
        scroll.addView(page)
        setContentView(scroll)
        page.addView(TextView(this).apply { text = "SRG TO CSV PRO – UNIVERSAL"; textSize = 23f; gravity = Gravity.CENTER; setPadding(0,12,0,20) })
        page.addView(TextView(this).apply { text = "مدير الملفات والأرشيف والتحويل"; textSize = 16f; gravity = Gravity.CENTER; setPadding(0,0,0,18) })
        addButton(page, "اختيار مجلد الهاتف وفحص ملفاته") { chooseFolder(pickSource) }
        addButton(page, "اختيار مجلد حفظ الملفات وفك الضغط") { chooseFolder(pickOutput) }
        addButton(page, "تحديث قائمة الملفات") { scan() }
        addButton(page, "تحديد كل الملفات") { selectAll(true) }
        addButton(page, "إلغاء تحديد الملفات") { selectAll(false) }
        addButton(page, "معاينة الملف المحدد") { previewSelected() }
        addButton(page, "ضغط الملفات المحددة إلى ZIP") { zipSelected() }
        addButton(page, "فك ZIP / RAR / 7Z / TAR / GZ / BZ2 / XZ") { extractSelected() }
        addButton(page, "فتح محوّل SRG إلى CSV") { openConverter() }
        status = TextView(this).apply { text = "اختر مجلداً للسماح للتطبيق بعرض ملفاته."; textSize = 14f; setPadding(4,18,4,12) }
        page.addView(status)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list)

        // Reuse the user's previously granted folder access and scan it on launch.
        val prefs = getSharedPreferences("srg_file_access", MODE_PRIVATE)
        val savedSource = prefs.getString("source_tree_uri", null)
        if (savedSource != null) {
            try {
                val uri = Uri.parse(savedSource)
                sourceRoot = DocumentFile.fromTreeUri(this, uri)
                if (sourceRoot != null) scan() else chooseFolder(pickSource)
            } catch (_: Exception) {
                chooseFolder(pickSource)
            }
        } else {
            status.text = "للبدء، اسمح للتطبيق بمجلد الملفات الذي تريد فحصه."
            chooseFolder(pickSource)
        }
    }

    private fun addButton(parent: LinearLayout, label: String, action: () -> Unit) {
        parent.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } })
    }

    private fun chooseFolder(request: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(intent, request)
    }

    @Deprecated("Deprecated by platform API but compatible with older Android versions")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        contentResolver.takePersistableUriPermission(uri, flags)
        when (requestCode) {
            pickSource -> {
                sourceRoot = DocumentFile.fromTreeUri(this, uri)
                getSharedPreferences("srg_file_access", MODE_PRIVATE).edit().putString("source_tree_uri", uri.toString()).apply()
                scan()
            }
            pickOutput -> {
                outputRoot = DocumentFile.fromTreeUri(this, uri)
                getSharedPreferences("srg_file_access", MODE_PRIVATE).edit().putString("output_tree_uri", uri.toString()).apply()
                status.text = "تم اختيار مجلد الحفظ: ${outputRoot?.name}"
            }
        }
    }

    private fun scan() {
        list.removeAllViews()
        checked.clear()
        val folder = sourceRoot
        if (folder == null) { status.text = "يجب اختيار مجلد المصدر أولاً."; return }
        val files = mutableListOf<DocumentFile>()
        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 12) return
            dir.listFiles().forEach { f ->
                if (f.isDirectory) walk(f, depth + 1) else files.add(f)
            }
        }
        try {
            walk(folder, 0)
            files.forEach { f ->
                val cb = CheckBox(this).apply {
                    text = "${f.name ?: "ملف"}  •  ${f.type ?: "نوع غير معروف"}"
                    tag = f.uri
                    setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) checked.add(f.uri) else checked.remove(f.uri)
                    }
                }
                list.addView(cb)
            }
            status.text = "تم العثور على ${files.size} ملفاً ضمن المجلدات المسموح بها."
        } catch (e: Exception) {
            status.text = "تعذر قراءة المجلد: ${e.localizedMessage}"
        }
    }

    private fun selectAll(value: Boolean) {
        for (i in 0 until list.childCount) (list.getChildAt(i) as? CheckBox)?.isChecked = value
        status.text = if (value) "تم تحديد جميع الملفات." else "تم إلغاء التحديد."
    }

    private fun selectedFiles(): List<DocumentFile> {
        val root = sourceRoot ?: return emptyList()
        return checked.mapNotNull { uri -> findDocument(root, uri, 0) }
    }

    private fun findDocument(dir: DocumentFile, uri: Uri, depth: Int): DocumentFile? {
        if (depth > 12) return null
        for (f in dir.listFiles()) {
            if (f.uri == uri) return f
            if (f.isDirectory) findDocument(f, uri, depth + 1)?.let { return it }
        }
        return null
    }

    private fun previewSelected() {
        val file = selectedFiles().firstOrNull()
        if (file == null) { status.text = "حدد ملفاً واحداً للمعاينة."; return }
        try {
            val text = contentResolver.openInputStream(file.uri)?.use { input ->
                val bytes = input.readNBytes(64 * 1024)
                String(bytes, Charsets.UTF_8)
            } ?: "تعذر فتح الملف."
            AlertDialog.Builder(this).setTitle(file.name ?: "معاينة الملف")
                .setMessage(text).setPositiveButton("إغلاق", null).show()
        } catch (e: Exception) { status.text = "تعذرت معاينة الملف: ${e.localizedMessage}" }
    }

    private fun outputFolder(): DocumentFile? {
        val existing = outputRoot
        if (existing != null && existing.canWrite()) return existing
        val saved = getSharedPreferences("srg_file_access", MODE_PRIVATE).getString("output_tree_uri", null)
        if (saved != null) {
            try {
                val restored = DocumentFile.fromTreeUri(this, Uri.parse(saved))
                if (restored != null && restored.canWrite()) {
                    outputRoot = restored
                    return restored
                }
            } catch (_: Exception) { }
        }
        val created = getExternalFilesDir("SRG-OUTPUT")?.let { DocumentFile.fromFile(it) }
        return created
    }

    private fun zipSelected() {
        val files = selectedFiles()
        if (files.isEmpty()) { status.text = "حدد الملفات التي تريد ضغطها أولاً."; return }
        val folder = outputFolder()
        if (folder == null) { status.text = "اختر مجلد حفظ صالحاً أولاً."; return }
        val target = folder.createFile("application/zip", "SRG-Selected-Files.zip")
        if (target == null) { status.text = "تعذر إنشاء ملف ZIP في مجلد الحفظ."; return }
        try {
            contentResolver.openOutputStream(target.uri, "w")!!.use { raw ->
                java.util.zip.ZipOutputStream(BufferedOutputStream(raw)).use { zip ->
                    files.forEach { f ->
                        val name = safeName(f.name ?: "file")
                        zip.putNextEntry(java.util.zip.ZipEntry(name))
                        contentResolver.openInputStream(f.uri)?.use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            status.text = "تم إنشاء الأرشيف: ${target.name} داخل ${folder.name ?: "مجلد الحفظ"}"
        } catch (e: Exception) {
            target.delete()
            status.text = "تعذر ضغط الملفات: ${e.localizedMessage}"
        }
    }

    private fun extractSelected() {
        val files = selectedFiles()
        val archives = files.filter { isArchive(it.name ?: "") }
        if (archives.isEmpty()) { status.text = "حدد أرشيف ZIP أو RAR أو 7Z أو TAR أو GZ أو BZ2 أو XZ."; return }
        val folder = outputFolder()
        if (folder == null) { status.text = "اختر مجلد حفظ أولاً."; return }
        var extracted = 0
        val errors = mutableListOf<String>()
        archives.forEach { archive ->
            try {
                status.text = "جارٍ فك ضغط: ${archive.name}"
                extracted += extractArchive(archive, folder)
            } catch (e: Exception) {
                errors.add("${archive.name}: ${e.localizedMessage ?: "خطأ غير معروف"}")
            }
        }
        status.text = if (errors.isEmpty()) "اكتمل فك الضغط. الملفات المستخرجة: $extracted" else "اكتمل جزئياً ($extracted ملف). " + errors.joinToString(" | ")
    }

    private fun isArchive(name: String): Boolean {
        val n = name.lowercase()
        return listOf(".zip", ".rar", ".7z", ".tar", ".tar.gz", ".tgz", ".gz", ".tar.bz2", ".tbz2", ".bz2", ".tar.xz", ".txz", ".xz").any { n.endsWith(it) }
    }

    private fun extractArchive(document: DocumentFile, destination: DocumentFile): Int {
        val name = document.name ?: "archive"
        val lower = name.lowercase()
        val temp = File(cacheDir, "archive-${System.nanoTime()}")
        contentResolver.openInputStream(document.uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
        try {
            return when {
                lower.endsWith(".zip") -> extractZip(temp, destination)
                lower.endsWith(".7z") -> extract7z(temp, destination)
                lower.endsWith(".rar") -> extractRar(temp, destination)
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> extractTar(GzipCompressorInputStream(BufferedInputStream(temp.inputStream())), destination)
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> extractTar(BZip2CompressorInputStream(BufferedInputStream(temp.inputStream())), destination)
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> extractTar(XZCompressorInputStream(BufferedInputStream(temp.inputStream())), destination)
                lower.endsWith(".tar") -> extractTar(BufferedInputStream(temp.inputStream()), destination)
                lower.endsWith(".gz") -> extractSingle(GzipCompressorInputStream(BufferedInputStream(temp.inputStream())), destination, name.removeSuffix(".gz"))
                lower.endsWith(".bz2") -> extractSingle(BZip2CompressorInputStream(BufferedInputStream(temp.inputStream())), destination, name.removeSuffix(".bz2"))
                lower.endsWith(".xz") -> extractSingle(XZCompressorInputStream(BufferedInputStream(temp.inputStream())), destination, name.removeSuffix(".xz"))
                else -> throw IOException("تنسيق أرشيف غير مدعوم")
            }
        } finally { temp.delete() }
    }

    private fun extractZip(file: File, destination: DocumentFile): Int {
        var count = 0
        ZipInputStream(BufferedInputStream(file.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = createSafeTarget(destination, entry.name, entry.isDirectory)
                if (!entry.isDirectory && out != null) {
                    contentResolver.openOutputStream(out.uri, "w")!!.use { zip.copyTo(it) }
                    count++
                }
                zip.closeEntry()
            }
        }
        return count
    }

    private fun extractTar(input: InputStream, destination: DocumentFile): Int {
        var count = 0
        TarArchiveInputStream(BufferedInputStream(input)).use { tar ->
            while (true) {
                val entry = tar.nextTarEntry ?: break
                if (entry.isSymbolicLink || entry.isLink) continue
                val out = createSafeTarget(destination, entry.name, entry.isDirectory)
                if (!entry.isDirectory && out != null) {
                    contentResolver.openOutputStream(out.uri, "w")!!.use { tar.copyTo(it) }
                    count++
                }
            }
        }
        return count
    }

    private fun extract7z(file: File, destination: DocumentFile): Int {
        var count = 0
        SevenZFile.builder().setFile(file).get().use { seven ->
            while (true) {
                val entry = seven.nextEntry ?: break
                val out = createSafeTarget(destination, entry.name, entry.isDirectory)
                if (!entry.isDirectory && out != null) {
                    contentResolver.openOutputStream(out.uri, "w")!!.use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val n = seven.read(buffer)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                        }
                    }
                    count++
                }
            }
        }
        return count
    }

    private fun extractRar(file: File, destination: DocumentFile): Int {
        var count = 0
        Archive(file).use { rar ->
            for (header: FileHeader in rar.fileHeaders) {
                // junrar's FileHeader does not expose isSymbolicLink; paths are validated before writing.
                if (header.isDirectory) continue
                val out = createSafeTarget(destination, header.fileNameString, false) ?: continue
                contentResolver.openOutputStream(out.uri, "w")!!.use { output -> rar.extractFile(header, output) }
                count++
            }
        }
        return count
    }

    private fun extractSingle(input: InputStream, destination: DocumentFile, outputName: String): Int {
        val out = createSafeTarget(destination, outputName, false) ?: throw IOException("اسم ملف غير صالح")
        contentResolver.openOutputStream(out.uri, "w")!!.use { input.copyTo(it) }
        input.close()
        return 1
    }

    private fun createSafeTarget(root: DocumentFile, rawPath: String, directory: Boolean): DocumentFile? {
        val normalized = rawPath.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.split('/').any { it == ".." || it.isBlank() }) return null
        val parts = normalized.split('/').map { safeName(it) }
        if (parts.isEmpty()) return null
        var parent = root
        for (part in parts.dropLast(1)) {
            parent = parent.findFile(part)?.takeIf { it.isDirectory } ?: parent.createDirectory(part) ?: return null
        }
        val last = parts.last()
        if (directory) return parent.findFile(last)?.takeIf { it.isDirectory } ?: parent.createDirectory(last)
        parent.findFile(last)?.delete()
        return parent.createFile("application/octet-stream", last)
    }

    private fun safeName(value: String): String {
        val cleaned = value.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.')
        return cleaned.take(120).ifBlank { "file" }
    }

    private fun openConverter() {
        startActivity(Intent(this, ConverterActivity::class.java))
    }
}
