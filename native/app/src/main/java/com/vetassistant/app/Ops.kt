package com.vetassistant.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.vetassistant.app.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

fun newId() = UUID.randomUUID().toString().replace("-", "").take(14)
fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
fun nowStamp(): String = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())

fun JSONArray.objs(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray.removeWhere(f: (JSONObject) -> Boolean) {
    for (i in length() - 1 downTo 0) if (optJSONObject(i)?.let(f) == true) remove(i)
}

/** منطق التطبيق فوق المخزن: الملف الشخصي، العمليات، الجزئيات، النماذج، التصدير. */
object Ops {
    // ---------- الإعدادات (يكتبها كل مستخدم بنفسه، لا قيم افتراضية) ----------
    fun profile(): JSONObject = Store.obj("profile")
    fun pf(k: String): String = profile().optString(k, "").trim()
    fun profileReady(): Boolean = pf("vet").isNotEmpty() && pf("municipality").isNotEmpty()
    fun setProfile(m: Map<String, String>) { val p = profile(); m.forEach { (k, v) -> p.put(k, v.trim()) }; Store.save() }

    fun docCfg() = DocCfg(vet = pf("vet"), avn = pf("avn"), municipality = pf("municipality"), wilaya = pf("wilaya"), place = pf("municipality"))
    fun hcCfg() = HcCfg(
        municipality = pf("municipality"), municipalityAr = pf("municipalityAr"), daira = pf("daira"), dairaAr = pf("dairaAr"),
        vet = pf("vet"), vetAr = pf("vetAr"), avn = pf("avn"), wilaya = pf("wilaya"), wilayaAr = pf("wilayaAr"),
    )

    // ---------- العمليات (حملات التلقيح) ----------
    fun campaigns(vac: String): List<JSONObject> =
        Store.arr("campaigns").objs().filter { it.optString("vaccine") == vac }.sortedByDescending { it.optString("created") }

    fun newCampaign(vac: JSONObject, name: String, initial: String = ""): JSONObject {
        val c = JSONObject().put("id", newId()).put("name", name).put("vaccine", vac.optString("id")).put("branch", vac.optString("branch"))
            .put("created", today() + nowStamp()).put("archived", false).put("initialDoses", initial)
        // العملية السابقة في الفرع نفسه تنتقل إلى «الملفات السابقة» في الأرشيف
        Store.arr("campaigns").objs().filter { it.optString("branch") == vac.optString("branch") && !it.optBoolean("archived", false) }.forEach { it.put("archived", true) }
        Store.arr("campaigns").put(c); Store.save(); return c
    }

    fun deleteCampaign(id: String) {
        Store.arr("campaigns").removeWhere { it.optString("id") == id }
        Store.arr("partials").removeWhere { it.optString("campaign") == id }
        Store.arr("monthlies").removeWhere { it.optString("campaign") == id }
        Store.save()
    }

    // ---------- النماذج ----------
    /** أحدث نموذج من نوع معيّن للقاح (أو المحدد صراحة في العملية). */
    fun templateOf(vac: String, kind: String): JSONObject? =
        Store.arr("templates").objs().lastOrNull { it.optString("vaccine") == vac && it.optString("kind") == kind }

    fun templateBytes(rec: JSONObject?): ByteArray? = rec?.let { templateFile(it.optString("id")).takeIf { f -> f.exists() }?.readBytes() }

    fun columns(bytes: ByteArray): List<Col> = analyzeDocx(Docx.open(bytes)).columns
    fun capacity(bytes: ByteArray): Int = analyzeDocx(Docx.open(bytes)).capacity

    // ---------- الجزئيات ----------
    fun partials(camp: String): List<JSONObject> = Store.arr("partials").objs().filter { it.optString("campaign") == camp }.sortedBy { it.optInt("number") }

    fun rowsOf(p: JSONObject): List<RowData> = p.optJSONArray("rows")?.objs()?.map { r ->
        val v = r.optJSONObject("v") ?: JSONObject()
        val m = HashMap<Int, String>()
        v.keys().forEach { k -> k.toIntOrNull()?.let { m[it] = v.optString(k) } }
        RowData(r.optString("b"), m)
    } ?: emptyList()

    fun toPartData(p: JSONObject) = PartData(
        p.optString("id"), p.optInt("number"), p.optInt("year"), p.optString("from"), p.optString("to"),
        p.optString("date"), p.optString("updatedAt"), "", rowsOf(p),
    )

    fun rowsToJson(rows: List<RowData>): JSONArray = JSONArray().also { a ->
        rows.forEach { r -> a.put(JSONObject().put("b", r.breederId).put("v", JSONObject().also { o -> r.values.forEach { (k, v) -> o.put(k.toString(), v) } })) }
    }

    fun savePartial(camp: String, existing: JSONObject?, number: Int, from: String, to: String, date: String, rows: List<RowData>): JSONObject {
        val p = existing ?: JSONObject().put("id", newId()).put("campaign", camp).also { Store.arr("partials").put(it) }
        p.put("number", number).put("year", (to.ifEmpty { date }.take(4)).toIntOrNull() ?: 0).put("from", from).put("to", to).put("date", date)
            .put("rows", rowsToJson(rows)).put("updatedAt", nowStamp())
        Store.save(); return p
    }

    fun deletePartial(id: String) { Store.arr("partials").removeWhere { it.optString("id") == id }; Store.save() }

    fun partInputs(cols: List<Col>, parts: List<PartData>): List<PartInput> {
        var off = 0
        return parts.sortedBy { it.number }.map { p ->
            val rows = p.rows.filter { isFilled(cols, it) }
            val pi = PartInput(p.number, p.year, p.from, p.to, p.date, off, rows.map { it.values }, sums(cols, rows))
            off += rows.size; pi
        }
    }

    // ---------- المربّون ----------
    fun breeders(): List<JSONObject> = Store.arr("breeders").objs()

    fun bTitle(b: JSONObject, ar: Boolean): String {
        fun s(k: String) = b.optString(k, "").trim()
        return if (ar) s("nameAr").ifEmpty { s("name") }.ifEmpty { s("nameFr") } else s("nameFr").ifEmpty { s("name") }.ifEmpty { s("nameAr") }
    }

    /** قيمة حقل عمود من سجل المربي، بحسب لغة عنوان العمود. */
    fun breederValue(b: JSONObject, c: Col): String {
        fun s(k: String) = b.optString(k, "").trim()
        val ar = c.isArabic
        return when (c.field) {
            "lookup", "nameAr", "nameFr" -> bTitle(b, if (c.field == "nameAr") true else if (c.field == "nameFr") false else ar)
            "fatherAr" -> s("fatherAr").ifEmpty { s("father") }
            "fatherFr" -> s("fatherFr").ifEmpty { s("father") }
            "area" -> s("area").ifEmpty { s("areaFr") }
            "areaAr" -> s("areaAr")
            "municipality" -> s("municipality").ifEmpty { s("municipalityFr") }
            "municipalityAr" -> s("municipalityAr")
            "card" -> s("card"); "cin" -> s("cin"); "cinDate" -> s("cinDate")
            "daira" -> s("daira"); "dairaAr" -> s("dairaAr")
            else -> ""
        }
    }

    /** بيانات المربي كخريطة لمحرك الشهادات. */
    fun breederMap(b: JSONObject): Map<String, String> = mapOf(
        "id" to b.optString("id"), "name" to b.optString("name"), "nameAr" to b.optString("nameAr"), "nameFr" to b.optString("nameFr"),
        "father" to b.optString("father"), "fatherAr" to b.optString("fatherAr"), "fatherFr" to b.optString("fatherFr"),
        "area" to b.optString("area"), "areaAr" to b.optString("areaAr"), "areaFr" to b.optString("areaFr"),
        "municipality" to b.optString("municipality"), "municipalityAr" to b.optString("municipalityAr"), "municipalityFr" to b.optString("municipalityFr"),
        "daira" to b.optString("daira"), "dairaAr" to b.optString("dairaAr"), "cin" to b.optString("cin"), "card" to b.optString("card"), "cinDate" to b.optString("cinDate"),
    )

    // ---------- الحصائل الشهرية المحفوظة (مدخلات فقط؛ الحساب يُعاد دائماً من الجزئيات) ----------
    fun monthRec(camp: String, month: String): JSONObject? =
        Store.arr("monthlies").objs().firstOrNull { it.optString("campaign") == camp && it.optString("month") == month }

    fun saveMonthRec(camp: String, month: String, lost: String, opening: String, received: String) {
        val r = monthRec(camp, month) ?: JSONObject().put("id", newId()).put("campaign", camp).put("month", month).also { Store.arr("monthlies").put(it) }
        r.put("lost", lost).put("opening", opening).put("received", received).put("savedAt", nowStamp())
        Store.save()
    }

    // ---------- تصدير ----------
    /** يكتب الملف في الكاش ويفتح قائمة المشاركة (حفظ/Word/WPS/تطبيق الطباعة). */
    fun share(ctx: Context, bytes: ByteArray, fileName: String) {
        val dir = File(ctx.cacheDir, "out").also { it.mkdirs() }
        val f = File(dir, fileName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_"))
        f.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val mime = if (f.name.endsWith(".xlsx")) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "حفظ أو إرسال").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun shareAs(ctx: Context, bytes: ByteArray, fileName: String) = share(ctx, bytes, fileName)

    fun open(ctx: Context, bytes: ByteArray, fileName: String) {
        val dir = File(ctx.cacheDir, "out").also { it.mkdirs() }
        val f = File(dir, fileName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_"))
        f.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, if (f.name.endsWith(".xlsx")) "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" else "application/vnd.openxmlformats-officedocument.wordprocessingml.document").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (e: Exception) { share(ctx, bytes, fileName) }
    }
}
