package com.srgcsvpro.universal

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.*
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {
    private val bg = Color.rgb(25, 26, 31)
    private val bar = Color.rgb(42, 48, 69)
    private val white = Color.WHITE
    private var currentDir: File? = null
    private var searchText = ""
    private var gridMode = false
    private var selecting = false
    private val selected = linkedSetOf<File>()
    private lateinit var pathLabel: TextView
    private lateinit var status: TextView
    private lateinit var listing: LinearLayout
    private lateinit var search: EditText
    private lateinit var searchBox: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private val internalRoot = File("/storage/emulated/0")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bar
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildScreen()
        if (hasStorageAccess()) showStorageHome() else requestStorageAccess()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        setContentView(root)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(bar); setPadding(12, 8, 12, 8) }
        root.addView(top, LinearLayout.LayoutParams(-1, 64))
        val back = iconButton("‹", 34) { goBack() }
        top.addView(back, LinearLayout.LayoutParams(42, 48))
        pathLabel = TextView(this).apply { setTextColor(white); textSize = 17f; typeface = Typeface.DEFAULT_BOLD; maxLines = 2; setOnClickListener { showStorageHome() } }
        top.addView(pathLabel, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(iconButton("⌕", 30) { toggleSearch() })
        top.addView(iconButton(if (gridMode) "☷" else "▤", 25) { gridMode = !gridMode; renderFiles() })
        top.addView(iconButton("⋮", 28) { showMenu() })
        searchBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; setPadding(12, 5, 12, 5) }
        search = EditText(this).apply { hint = "بحث في هذا المجلد"; setTextColor(white); setHintTextColor(Color.LTGRAY); singleLine = true }
        searchBox.addView(search, LinearLayout.LayoutParams(0, 48, 1f))
        search.addTextChangedListener(SimpleTextWatcher { searchText = it; renderFiles() })
        searchBox.addView(iconButton("×", 24) { search.setText(""); searchBox.visibility = View.GONE })
        root.addView(searchBox)
        status = TextView(this).apply { setTextColor(Color.LTGRAY); textSize = 12f; setPadding(16, 7, 16, 7) }
        root.addView(status)
        scroll = ScrollView(this)
        listing = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listing)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(8, 6, 8, 6) }
        root.addView(bottom)
        bottom.addView(actionButton("تحديد") { selecting = !selecting; selected.clear(); renderFiles() }, LinearLayout.LayoutParams(0, 48, 1f))
        bottom.addView(actionButton("ضغط ZIP") { zipSelected() }, LinearLayout.LayoutParams(0, 48, 1f))
        bottom.addView(actionButton("فك الأرشيف") { extractSelected() }, LinearLayout.LayoutParams(0, 48, 1f))
        bottom.addView(actionButton("SRG → CSV") { openConverter() }, LinearLayout.LayoutParams(0, 48, 1f))
    }

    private fun iconButton(label: String, size: Int, action: () -> Unit): TextView =
        TextView(this).apply { text = label; textSize = size.toFloat(); gravity = Gravity.CENTER; setTextColor(white); setOnClickListener { action() } }

    private fun actionButton(label: String, action: () -> Unit): TextView =
        TextView(this).apply { text = label; textSize = 12f; gravity = Gravity.CENTER; setTextColor(white); setPadding(4, 6, 4, 6); setOnClickListener { action() } }

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            AlertDialog.Builder(this).setTitle("السماح بإدارة الملفات")
                .setMessage("يحتاج التطبيق إلى إذن إدارة الملفات لعرض الملفات والمجلدات المشتركة على الهاتف وبطاقة SD. لن يصل إلى مجلدات التطبيقات الخاصة أو البيانات المحمية.")
                .setPositiveButton("منح الإذن") { _, _ ->
                    try {
                        startActivityForResult(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")), 880)
                    } catch (_: Exception) {
                        startActivityForResult(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), 880)
                    }
                }.setNegativeButton("لاحقاً") { _, _ -> showPermissionRequired() }.show()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 881)
        }
    }

    private fun showPermissionRequired() {
        listing.removeAllViews()
        pathLabel.text = "مدير الملفات"
        addMessage("يجب منح إذن الوصول إلى الملفات حتى تظهر المجلدات هنا.")
        listing.addView(actionButton("منح الإذن الآن") { requestStorageAccess() })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 880) {
            if (hasStorageAccess()) showStorageHome() else showPermissionRequired()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 881 && hasStorageAccess()) showStorageHome() else if (requestCode == 881) showPermissionRequired()
    }

    private fun storageRoots(): List<File> {
        val roots = linkedMapOf<String, File>()
        if (internalRoot.exists()) roots[internalRoot.absolutePath] = internalRoot
        val storage = File("/storage")
        storage.listFiles()?.filter { it.isDirectory && it.canRead() && it.name != "emulated" && it.name != "self" }?.forEach { roots[it.absolutePath] = it }
        return roots.values.toList()
    }

    private fun showStorageHome() {
        if (!hasStorageAccess()) { showPermissionRequired(); return }
        currentDir = null
        selected.clear()
        pathLabel.text = "أماكن التخزين"
        listing.removeAllViews()
        val roots = storageRoots()
        roots.forEach { dir ->
            val total = dir.totalSpace
            val free = dir.freeSpace
            addStorageRow(dir, total, free)
        }
        status.text = "وحدات التخزين المتاحة: ${roots.size}"
    }

    private fun addStorageRow(dir: File, total: Long, free: Long) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(16, 13, 16, 13) }
        row.addView(TextView(this).apply { text = "▣"; textSize = 30f; setTextColor(Color.LTGRAY) }, LinearLayout.LayoutParams(58, 58))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = if (dir == internalRoot) "ذاكرة الجهاز" else "بطاقة SD"; textSize = 19f; setTextColor(white) })
        col.addView(TextView(this).apply { text = dir.absolutePath + "\nمتاح ${formatSize(free)} من ${formatSize(total)}"; textSize = 12f; setTextColor(Color.LTGRAY) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.setOnClickListener { navigate(dir) }
        listing.addView(row)
        addDivider()
    }

    private fun navigate(dir: File) {
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
            status.text = "لا يمكن قراءة هذا المجلد."
            return
        }
        currentDir = dir
        selected.clear()
        selecting = false
        searchText = ""
        if (::search.isInitialized) search.setText("")
        pathLabel.text = dir.name.ifBlank { dir.absolutePath }
        renderFiles()
    }

    private fun renderFiles() {
        listing.removeAllViews()
        val dir = currentDir ?: run { showStorageHome(); return }
        val all = try { dir.listFiles()?.toList() ?: emptyList() } catch (_: Exception) { emptyList() }
        val filtered = all.filter { it.name.contains(searchText, ignoreCase = true) }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
        status.text = "${filtered.size} عنصر • ${dir.absolutePath}"
        if (filtered.isEmpty()) addMessage(if (all.isEmpty()) "هذا المجلد فارغ أو لا يمكن قراءته." else "لا توجد نتائج مطابقة.")
        filtered.forEach { file -> addFileRow(file) }
    }

    private fun addFileRow(file: File) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(14, 8, 12, 8) }
        if (selecting) {
            val check = CheckBox(this).apply { isChecked = selected.contains(file); buttonTintList = android.content.res.ColorStateList.valueOf(Color.LTGRAY); setOnCheckedChangeListener { _, yes -> if (yes) selected.add(file) else selected.remove(file) } }
            row.addView(check)
        }
        row.addView(TextView(this).apply {
            text = when { file.isDirectory -> "📁"; isArchive(file.name) -> "🗜"; file.extension.lowercase() in listOf("jpg","jpeg","png","webp","gif") -> "▧"; file.extension.lowercase() in listOf("mp3","wav","m4a","ogg") -> "♫"; file.extension.lowercase() in listOf("mp4","mkv","avi","mov") -> "▣"; else -> "▤" }
            textSize = 27f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(54, 54))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = file.name; textSize = 17f; setTextColor(white); maxLines = 1 })
        val detail = if (file.isDirectory) {
            val n = file.list()?.size ?: 0
            "${n} عنصر"
        } else "${formatSize(file.length())} • ${file.extension.uppercase().ifBlank { "FILE" }}"
        col.addView(TextView(this).apply { text = detail; textSize = 12f; setTextColor(Color.LTGRAY) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.setOnClickListener {
            if (selecting) { if (selected.contains(file)) selected.remove(file) else selected.add(file); renderFiles() }
            else if (file.isDirectory) navigate(file) else openFile(file)
        }
        row.setOnLongClickListener { selecting = true; selected.add(file); renderFiles(); true }
        listing.addView(row)
        addDivider()
    }

    private fun addDivider() { listing.addView(View(this).apply { setBackgroundColor(Color.rgb(55,56,62)) }, LinearLayout.LayoutParams(-1, 1)) }
    private fun addMessage(message: String) { listing.addView(TextView(this).apply { text = message; textSize = 15f; setTextColor(Color.LTGRAY); setPadding(20, 24, 20, 24) }) }

    private fun goBack() {
        val dir = currentDir ?: return
        if (dir.absolutePath == internalRoot.absolutePath || dir.parentFile == null || dir.parentFile?.absolutePath == "/storage") showStorageHome()
        else navigate(dir.parentFile!!)
    }

    @Deprecated("Compatibility callback for Android back navigation")
    override fun onBackPressed() {
        if (searchBox.visibility == View.VISIBLE) { searchBox.visibility = View.GONE; search.setText(""); return }
        if (selecting) { selecting = false; selected.clear(); renderFiles(); return }
        if (currentDir != null) goBack() else super.onBackPressed()
    }

    private fun toggleSearch() {
        searchBox.visibility = if (searchBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (searchBox.visibility == View.VISIBLE) search.requestFocus()
    }

    private fun showMenu() {
        val options = arrayOf("أماكن التخزين", "تحديث القائمة", "تحديد الكل", "إلغاء التحديد", "معاينة أول ملف محدد", "اختيار مجلد الحفظ", "فتح محوّل SRG إلى CSV", "معلومات التطبيق")
        AlertDialog.Builder(this).setItems(options) { _, which ->
            when (which) {
                0 -> showStorageHome()
                1 -> renderFiles()
                2 -> { selecting = true; currentDir?.listFiles()?.forEach { selected.add(it) }; renderFiles() }
                3 -> { selected.clear(); selecting = false; renderFiles() }
                4 -> selected.firstOrNull()?.let { previewFile(it) } ?: run { status.text = "حدد ملفاً أولاً." }
                5 -> chooseOutputFolder()
                6 -> openConverter()
                7 -> AlertDialog.Builder(this).setMessage("مدير ملفات مع ضغط وفك أرشيفات وتحويل SRG إلى CSV.").setPositiveButton("حسناً", null).show()
            }
        }.show()
    }

    private fun chooseOutputFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, 882)
    }

    private var outputTreeUri: Uri? = null

    private fun openFile(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) {
            previewFile(file)
        }
    }

    private fun previewFile(file: File) {
        try {
            val content = file.inputStream().buffered().use { input -> String(input.readNBytes(48 * 1024), Charsets.UTF_8) }
            AlertDialog.Builder(this).setTitle(file.name).setMessage(content).setPositiveButton("إغلاق", null).show()
        } catch (e: Exception) { status.text = "تعذرت معاينة الملف: ${e.localizedMessage}" }
    }

    private fun zipSelected() {
        val files = selected.toList()
        if (files.isEmpty()) { status.text = "حدد ملفات أو مجلدات أولاً."; return }
        val parent = currentDir ?: internalRoot
        val out = File(parent, "SRG-Archive-${System.currentTimeMillis()}.zip")
        try {
            ZipOutputStream(BufferedOutputStream(out.outputStream())).use { zip ->
                files.forEach { file -> addToZip(file, file.name, zip) }
            }
            status.text = "تم إنشاء ${out.name}"
            selecting = false; selected.clear(); renderFiles()
        } catch (e: Exception) { out.delete(); status.text = "فشل الضغط: ${e.localizedMessage}" }
    }

    private fun addToZip(file: File, entryName: String, zip: ZipOutputStream) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { addToZip(it, "$entryName/${it.name}", zip) }
        } else {
            zip.putNextEntry(java.util.zip.ZipEntry(entryName))
            file.inputStream().buffered().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }

    private fun extractSelected() {
        val archives = selected.filter { it.isFile && isArchive(it.name) }
        if (archives.isEmpty()) { status.text = "حدد أرشيفاً واحداً أو أكثر."; return }
        var count = 0
        val errors = mutableListOf<String>()
        archives.forEach { archive ->
            try {
                val dest = File(archive.parentFile, archive.name.substringBeforeLast('.', archive.name) + "_extracted")
                dest.mkdirs()
                count += extractArchive(archive, dest)
            } catch (e: Exception) { errors.add("${archive.name}: ${e.localizedMessage}") }
        }
        status.text = if (errors.isEmpty()) "اكتمل فك الضغط: $count ملفاً." else "اكتمل جزئياً: $count ملفاً. " + errors.joinToString(" | ")
        selecting = false; selected.clear(); renderFiles()
    }

    private fun isArchive(name: String): Boolean {
        val n = name.lowercase()
        return listOf(".zip", ".rar", ".7z", ".tar", ".tar.gz", ".tgz", ".gz", ".tar.bz2", ".tbz2", ".bz2", ".tar.xz", ".txz", ".xz").any { n.endsWith(it) }
    }

    private fun extractArchive(file: File, destination: File): Int {
        val lower = file.name.lowercase()
        return when {
            lower.endsWith(".zip") -> extractZip(file, destination)
            lower.endsWith(".7z") -> extract7z(file, destination)
            lower.endsWith(".rar") -> extractRar(file, destination)
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> extractTar(GzipCompressorInputStream(BufferedInputStream(file.inputStream())), destination)
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> extractTar(BZip2CompressorInputStream(BufferedInputStream(file.inputStream())), destination)
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> extractTar(XZCompressorInputStream(BufferedInputStream(file.inputStream())), destination)
            lower.endsWith(".tar") -> extractTar(file.inputStream(), destination)
            lower.endsWith(".gz") -> extractSingle(GzipCompressorInputStream(BufferedInputStream(file.inputStream())), destination, file.name.removeSuffix(".gz"))
            lower.endsWith(".bz2") -> extractSingle(BZip2CompressorInputStream(BufferedInputStream(file.inputStream())), destination, file.name.removeSuffix(".bz2"))
            lower.endsWith(".xz") -> extractSingle(XZCompressorInputStream(BufferedInputStream(file.inputStream())), destination, file.name.removeSuffix(".xz"))
            else -> 0
        }
    }

    private fun safeOutput(root: File, path: String): File? {
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.split('/').any { it == ".." || it.isBlank() }) return null
        val target = File(root, normalized).canonicalFile
        val rootPath = root.canonicalPath.trimEnd(File.separatorChar) + File.separator
        if (target.canonicalPath != root.canonicalPath && !target.canonicalPath.startsWith(rootPath)) return null
        return target
    }

    private fun extractZip(file: File, dest: File): Int {
        var count = 0
        ZipInputStream(BufferedInputStream(file.inputStream())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = safeOutput(dest, entry.name)
                if (out != null) {
                    if (entry.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) }; count++ }
                }
                zip.closeEntry()
            }
        }
        return count
    }

    private fun extractTar(input: InputStream, dest: File): Int {
        var count = 0
        TarArchiveInputStream(BufferedInputStream(input)).use { tar ->
            while (true) {
                val entry = tar.nextTarEntry ?: break
                if (entry.isSymbolicLink || entry.isLink) continue
                val out = safeOutput(dest, entry.name) ?: continue
                if (entry.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { tar.copyTo(it) }; count++ }
            }
        }
        return count
    }

    private fun extract7z(file: File, dest: File): Int {
        var count = 0
        SevenZFile.builder().setFile(file).get().use { seven ->
            while (true) {
                val entry = seven.nextEntry ?: break
                val out = safeOutput(dest, entry.name) ?: continue
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { output ->
                        val buffer = ByteArray(32768)
                        while (true) { val n = seven.read(buffer); if (n <= 0) break; output.write(buffer, 0, n) }
                    }
                    count++
                }
            }
        }
        return count
    }

    private fun extractRar(file: File, dest: File): Int {
        var count = 0
        Archive(file).use { rar ->
            for (header: FileHeader in rar.fileHeaders) {
                if (header.isDirectory) continue
                val out = safeOutput(dest, header.fileNameString) ?: continue
                out.parentFile?.mkdirs()
                out.outputStream().use { rar.extractFile(header, it) }
                count++
            }
        }
        return count
    }

    private fun extractSingle(input: InputStream, dest: File, name: String): Int {
        val out = safeOutput(dest, name) ?: throw IOException("مسار غير صالح")
        out.parentFile?.mkdirs()
        out.outputStream().use { input.copyTo(it) }
        input.close()
        return 1
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    private fun openConverter() { startActivity(Intent(this, ConverterActivity::class.java)) }
}

private class SimpleTextWatcher(val changed: (String) -> Unit) : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { changed(s?.toString() ?: "") }
    override fun afterTextChanged(s: android.text.Editable?) {}
}
