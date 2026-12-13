package com.vetassistant.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter

/** المجموعات كما في قاعدة بيانات تطبيق الويب القديم (للتوافق التام مع ملف النسخة الاحتياطية). */
object Cols {
    val arrays = listOf(
        "breeders", "operations", "certificates", "monthlyReports", "finalReports",
        "templates", "campaigns", "partials", "files", "monthlies", "regChanges",
    )
    val objects = listOf("nameCorrections", "dictionary", "profile")
}

/** مخزن البيانات: ملف JSON واحد في ذاكرة التطبيق الخاصة، وملفات القوالب والأرشيف بجانبه. */
object Store {
    private lateinit var dir: File
    private lateinit var dbFile: File
    private var root = JSONObject()

    /** يتغير عند كل حفظ ليعيد رسم الشاشات التي تقرأ البيانات. */
    var rev by mutableIntStateOf(0)
        private set

    fun init(ctx: Context) {
        if (::dir.isInitialized) return
        dir = ctx.filesDir
        dbFile = File(dir, "db.json")
        root = try {
            if (dbFile.exists()) JSONObject(dbFile.readText()) else JSONObject()
        } catch (e: Exception) {
            JSONObject()
        }
        normalize(root)
    }

    private fun normalize(o: JSONObject) {
        for (k in Cols.arrays) if (o.optJSONArray(k) == null) o.put(k, JSONArray())
        for (k in Cols.objects) if (o.optJSONObject(k) == null) o.put(k, JSONObject())
    }

    fun arr(name: String): JSONArray = root.optJSONArray(name) ?: JSONArray().also { root.put(name, it) }
    fun obj(name: String): JSONObject = root.optJSONObject(name) ?: JSONObject().also { root.put(name, it) }

    fun count(name: String): Int = arr(name).length()

    @Synchronized
    fun save() {
        val tmp = File(dir, "db.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(dbFile)) {
            dbFile.writeText(tmp.readText())
            tmp.delete()
        }
        rev++
    }

    // ---------- ملفات القوالب والأرشيف ----------

    fun blobDir(kind: String): File = File(dir, "blobs/$kind").also { it.mkdirs() }

    // ---------- استيراد وتصدير النسخة الاحتياطية ----------

    class ImportResult(val ok: Boolean, val message: String)

    /** يستورد ملف نسخة احتياطية (db أو db + templateFiles + archiveFiles) ويستبدل البيانات الحالية. */
    fun importBackup(ctx: Context, uri: Uri): ImportResult {
        val text = try {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            null
        } ?: return ImportResult(false, "تعذّرت قراءة الملف")
        val j = try {
            JSONObject(text)
        } catch (e: Exception) {
            return ImportResult(false, "الملف ليس نسخة احتياطية صالحة")
        }
        if (Cols.arrays.none { j.optJSONArray(it) != null }) {
            return ImportResult(false, "الملف لا يحتوي بيانات التطبيق")
        }
        val tpl = j.optJSONObject("templateFiles")
        val arc = j.optJSONObject("archiveFiles")
        j.remove("templateFiles")
        j.remove("archiveFiles")
        normalize(j)
        root = j
        writeBlobs("templates", tpl)
        writeBlobs("archive", arc)
        save()
        return ImportResult(
            true,
            "تم الاستيراد: ${count("breeders")} مربٍّ، ${count("operations")} عملية، ${count("certificates")} شهادة",
        )
    }

    private fun writeBlobs(kind: String, m: JSONObject?) {
        val d = blobDir(kind)
        d.listFiles()?.forEach { it.delete() }
        if (m == null) return
        val it = m.keys()
        while (it.hasNext()) {
            val id = it.next()
            val b64 = m.optString(id)
            if (b64.isEmpty()) continue
            try {
                val data = Base64.decode(b64.substringAfter("base64,", b64), Base64.DEFAULT)
                File(d, safeName(id)).writeBytes(data)
            } catch (e: Exception) {
            }
        }
    }

    private fun safeName(id: String) = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** يكتب نسخة كاملة بصيغة التطبيق القديم نفسها (يمكن استيرادها في أي من النسختين). */
    fun exportBackup(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.openOutputStream(uri)?.let { os ->
            OutputStreamWriter(os, Charsets.UTF_8).buffered().use { w ->
                w.write("{")
                var first = true
                val keys = root.keys().asSequence().toList()
                for (k in keys) {
                    if (!first) w.write(",")
                    first = false
                    w.write(JSONObject.quote(k)); w.write(":"); w.write(JSONObject.wrap(root.get(k)).toString())
                }
                for ((name, kind) in listOf("templateFiles" to "templates", "archiveFiles" to "archive")) {
                    if (!first) w.write(",")
                    first = false
                    w.write(JSONObject.quote(name)); w.write(":{")
                    var f2 = true
                    blobDir(kind).listFiles()?.forEach { f ->
                        if (!f2) w.write(",")
                        f2 = false
                        w.write(JSONObject.quote(f.name)); w.write(":")
                        w.write(JSONObject.quote(Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)))
                    }
                    w.write("}")
                }
                w.write("}")
            }
            true
        } ?: false
    } catch (e: Exception) {
        false
    }
}
