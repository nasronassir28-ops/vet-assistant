package com.vetassistant.app.core

import java.text.Normalizer

/**
 * سجل المربين الذكي (نقي بلا Android): مطابقة الأسماء، قاموس فرنسي-عربي يتعلم من تصحيحات المستخدم،
 * الاستيراد من Word/Excel/CSV مع الدمج دون تكرار. منقول من التطبيق القديم.
 * المربي = خريطة نصوص (id, name, nameAr, nameFr, fatherFr, fatherAr, area, areaAr, municipality, municipalityAr, daira, dairaAr, card, cin, cinDate, phone, notes…).
 * علامات المراجعة (ترجمة آلية تقريبية) تُحفظ كمفاتيح "review:<field>" = "1".
 */
typealias Brd = MutableMap<String, String>

class Dict(
    val tokens: MutableMap<String, String> = LinkedHashMap(),
    val cand: MutableMap<String, MutableMap<String, Int>> = LinkedHashMap(),
    val places: MutableMap<String, Pair<String, String>> = LinkedHashMap(),
) { var ver = 0 }

private val DICT0: Map<String, String> = mapOf(
    "med" to "محمد", "mohamed" to "محمد", "mohammed" to "محمد", "mohamad" to "محمد", "mhamed" to "محمد", "mhammed" to "محمد",
    "ahmed" to "أحمد", "ahmad" to "أحمد", "aek" to "عبد القادر", "abdelkader" to "عبد القادر", "abdelkrim" to "عبد الكريم",
    "abderrahmane" to "عبد الرحمن", "abderrahman" to "عبد الرحمن", "abdelaziz" to "عبد العزيز", "abdallah" to "عبد الله",
    "abdellah" to "عبد الله", "abdelhamid" to "عبد الحميد", "abdelmadjid" to "عبد المجيد", "abdelmalek" to "عبد الملك",
    "abdelghani" to "عبد الغني", "abdelwahab" to "عبد الوهاب", "ali" to "علي", "omar" to "عمر", "youcef" to "يوسف",
    "youssef" to "يوسف", "brahim" to "إبراهيم", "ibrahim" to "إبراهيم", "ismail" to "إسماعيل", "mustapha" to "مصطفى",
    "mostefa" to "مصطفى", "mokhtar" to "مختار", "nacer" to "ناصر", "nasser" to "ناصر", "taher" to "الطاهر", "tahar" to "الطاهر",
    "hadj" to "الحاج", "hadji" to "الحاج", "ben" to "بن", "bn" to "بن", "ould" to "ولد", "belkacem" to "بلقاسم", "salah" to "صالح",
    "saleh" to "صالح", "kaddour" to "قدور", "djilali" to "الجيلالي", "djelloul" to "الجيلالي", "miloud" to "ميلود", "bachir" to "بشير",
    "lakhdar" to "لخضر", "mabrouk" to "مبروك", "slimane" to "سليمان", "sliman" to "سليمان", "djamel" to "جمال", "kamel" to "كمال",
)

private fun isAr(s: String?) = (s ?: "").any { it in '؀'..'ۿ' }
private fun String.nfd() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "")

object Reg {
    // ---------- تطبيع ----------
    fun arNorm(s: String) = s.replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "").replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
    fun latNorm(s: String) = s.lowercase().nfd()

    /** تطبيع الأسماء للمقارنة (عربي/لاتيني) */
    fun nb(s: String?): String = (s ?: "").lowercase().nfd().replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ش', 'س')
        .replace(Regex("[\\u064B-\\u0670\\u0640]"), "").replace(Regex("[^\\u0600-\\u06FFa-z0-9]"), "")

    fun phon(w0: String): String {
        var w = latNorm(w0).replace(Regex("[^a-z]"), "")
        w = w.replace(Regex("c(?=[ei])"), "s").replace("dh", "d").replace("kh", "x").replace("gh", "g").replace("th", "t").replace(Regex("sh|ch"), "c")
            .replace("ph", "f").replace("q", "k").replace(Regex("aou|aw|ou|oo"), "u").replace(Regex("ei|ey|ai|ay|ee|ii|y"), "i").replace("o", "u").replace("e", "a")
        return w.replace(Regex("(.)\\1+"), "$1")
    }

    fun dictAr(lat: String, d: Dict): String = d.tokens[lat] ?: DICT0[lat] ?: ""

    // ---------- رموز الأسماء ----------
    class Tok(val ar: String, val lat: String)

    fun tokens(name: String, d: Dict): List<Tok> {
        val out = ArrayList<Tok>()
        name.replace(Regex("[-_.,()/،]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { t ->
            if (isAr(t)) {
                var a = arNorm(t).replace(Regex("[^\\u0600-\\u06FF]"), "")
                a = a.replace(Regex("^ال(?=.{3})"), "")
                if (a.isNotEmpty()) out.add(Tok(a, ""))
                return@forEach
            }
            val lat = latNorm(t).replace(Regex("[^a-z]"), "")
            if (lat.isEmpty() || lat == "el" || lat == "al") return@forEach
            val ar = dictAr(lat, d)
            if (ar.isNotEmpty()) {
                val parts = ar.split(Regex("\\s+")).map { arNorm(it).replace(Regex("^ال(?=.{3})"), "") }
                if (parts.size > 1) { parts.forEach { out.add(Tok(it, "")) }; return@forEach }
                out.add(Tok(parts[0], phon(lat))); return@forEach
            }
            out.add(Tok("", phon(lat.replace(Regex("^(el|al)(?=.{3})"), ""))))
        }
        return out
    }

    fun key(t: List<Tok>) = t.map { it.ar + "|" + it.lat }.sorted().joinToString(" ")

    fun lev(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val c = IntArray(b.length + 1); c[0] = i
            for (j in 1..b.length) c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            p = c
        }
        return p[b.length]
    }

    fun simStr(a: String, b: String): Double = if (a.isEmpty() || b.isEmpty()) 0.0 else if (a == b) 1.0 else 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)
    fun tokSim(t: Tok, u: Tok): Double = maxOf(if (t.ar.isNotEmpty() && u.ar.isNotEmpty()) simStr(t.ar, u.ar) else 0.0, if (t.lat.isNotEmpty() && u.lat.isNotEmpty()) simStr(t.lat, u.lat) else 0.0)

    fun score(A: List<Tok>, B: List<Tok>): Double {
        if (A.isEmpty() || B.isEmpty()) return 0.0
        val (S, L) = if (A.size <= B.size) A to B else B to A
        val used = BooleanArray(L.size)
        var sum = 0.0
        var minS = 1.0
        S.forEach { t ->
            var bi = -1; var bs = 0.0
            L.forEachIndexed { j, u -> if (!used[j]) { val s = tokSim(t, u); if (s > bs) { bs = s; bi = j } } }
            if (bi >= 0) used[bi] = true
            sum += bs; if (bs < minS) minS = bs
        }
        var sc = (sum / S.size) * (0.6 + 0.4 * (S.size.toDouble() / L.size))
        if (minS < 0.6) sc *= 0.8
        return sc
    }

    fun namesOf(b: Brd): List<String> = listOf(b["name"], b["nameAr"], b["nameFr"]).filter { !it.isNullOrBlank() }.map { it!! }
    private fun fathersOf(b: Brd) = listOf(b["father"], b["fatherAr"], b["fatherFr"]).filter { !it.isNullOrBlank() }.map { it!! }

    private fun fatherSim(list: List<String>, b: Brd, d: Dict): Double? {
        val A = list.filter { it.isNotBlank() }
        val B = fathersOf(b)
        if (A.isEmpty() || B.isEmpty()) return null
        var best = 0.0
        A.forEach { a -> val ta = tokens(a, d); B.forEach { x -> val sc = score(ta, tokens(x, d)); if (sc > best) best = sc } }
        return best
    }

    private fun sameNum(a: String?, b: String?): Int? {
        val x = (a ?: "").replace(Regex("[\\s\\-/]"), "").lowercase()
        val y = (b ?: "").replace(Regex("[\\s\\-/]"), "").lowercase()
        return if (x.isNotEmpty() && y.isNotEmpty()) (if (x == y) 1 else 0) else null
    }

    fun completeness(b: Brd) = listOf("nameAr", "nameFr", "fatherAr", "fatherFr", "municipality", "area", "card", "cin", "cinDate").count { !b[it].isNullOrBlank() }

    class Match(val b: Brd, val score: Double, val kind: String)
    private val RANK = mapOf("cin" to 5, "exact" to 4, "high" to 3, "cinTypo" to 2, "prefix" to 1, "doubt" to 0)

    private fun isPrefix(v: String, names: List<String>): Boolean {
        val n = nb(v)
        if (n.length < 3) return false
        return names.any { val m = nb(it); m.length > n.length && m.startsWith(n) }
    }

    fun find(v0: String, all: List<Brd>, d: Dict, cin0: String = "", card: String = "", fathers: List<String> = emptyList(), exclude: String = ""): Match? {
        val v = v0.trim()
        if (v.length < 2) return null
        val T = tokens(v, d)
        if (T.isEmpty()) return null
        val key = key(T)
        val cin = cin0.replace(Regex("\\s"), "")
        var best: Match? = null
        val prefixes = ArrayList<Brd>()
        for (b in all) {
            if (exclude.isNotEmpty() && b["id"] == exclude) continue
            val names = namesOf(b)
            if (names.isEmpty() && !(cin.isNotEmpty() && !b["cin"].isNullOrEmpty())) continue
            var bs = 0.0
            var ex = false
            names.forEach { n -> val T2 = tokens(n, d); if (key(T2) == key) ex = true; val s = score(T, T2); if (s > bs) bs = s }
            var kind: String? = if (ex) "exact" else if (bs >= 0.92) "high" else if (bs >= 0.75) "doubt" else null
            if (kind == null && isPrefix(v, names)) { prefixes.add(b); kind = "prefix" }
            val bc = (b["cin"] ?: "").replace(Regex("\\s"), "")
            val fs = fatherSim(fathers, b, d)
            val cardEq = sameNum(card, b["card"])
            if (cin.isNotEmpty() && bc.isNotEmpty()) {
                if (bc == cin) { kind = "cin"; bs = 1.0 } else kind = null
            } else if (kind != null && cardEq == 0) kind = null
            else if (cardEq == 1 && kind != null && kind != "prefix") { kind = "cin"; bs = maxOf(bs, 0.95) }
            if (kind != null && kind != "cin") {
                if (fs != null && fs < 0.8) kind = null
                else if (fs != null && fs >= 0.9 && bs >= 0.85 && (kind == "doubt" || kind == "prefix")) kind = "high"
            }
            if (kind == null) continue
            val cur = best
            if (cur == null || RANK[kind]!! > RANK[cur.kind]!! || (RANK[kind] == RANK[cur.kind] && (bs > cur.score || (bs == cur.score && completeness(b) > completeness(cur.b))))) best = Match(b, bs, kind)
        }
        if (best != null && best.kind == "prefix" && prefixes.size > 1) return null
        return best
    }

    // ---------- الترجمة ----------
    private val LAT2AR: List<Pair<Regex, String>> = listOf(
        "ch" to "ش", "ou" to "و", "dj" to "ج", "kh" to "خ", "gh" to "غ", "th" to "ث", "ph" to "ف", "ai" to "اي", "ei" to "ي", "ee" to "ي", "oo" to "و",
        "a" to "ا", "b" to "ب", "c" to "ك", "d" to "د", "e" to "ي", "f" to "ف", "g" to "ڨ", "h" to "ه", "i" to "ي", "j" to "ج", "k" to "ك", "l" to "ل",
        "m" to "م", "n" to "ن", "o" to "و", "p" to "ب", "q" to "ق", "r" to "ر", "s" to "س", "t" to "ت", "u" to "و", "v" to "ڤ", "w" to "و", "x" to "كس", "y" to "ي", "z" to "ز",
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }

    fun arabicizeLatin(w: String): String { var out = w; for ((re, ch) in LAT2AR) out = out.replace(re, ch); return out }

    class Tr(val text: String, val sure: Boolean)

    fun translate(fr: String, d: Dict): Tr {
        val parts = fr.replace(Regex("[-_.,()/]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return Tr("", true)
        val out = ArrayList<String>()
        var sure = true
        for (w in parts) {
            if (isAr(w)) { out.add(w); continue }
            val lat = latNorm(w).replace(Regex("[^a-z]"), "")
            if (lat.isEmpty() || lat == "el" || lat == "al") continue
            val ar = dictAr(lat, d)
            if (ar.isNotEmpty()) { out.add(ar); continue }
            sure = false; out.add(arabicizeLatin(w))
        }
        return Tr(out.joinToString(" "), sure)
    }

    fun placeKey(s: String, d: Dict) = tokens(s, d).map { it.lat.ifEmpty { it.ar } }.sorted().joinToString(" ")

    fun placeAr(s: String, d: Dict): String {
        val k = placeKey(s, d)
        if (k.isEmpty()) return ""
        d.places[k]?.let { return it.second }
        var best = ""; var bs = 0.0
        d.places.forEach { (x, v) -> val sc = simStr(k, x); if (sc > bs) { bs = sc; best = v.second } }
        return if (bs >= 0.9) best else ""
    }

    fun translatePlace(fr: String, d: Dict): Tr { val pa = placeAr(fr, d); return if (pa.isNotEmpty()) Tr(pa, true) else translate(fr, d) }

    /** يتعلم أزواج (فرنسي → عربي) من تصحيح المستخدم. */
    fun learnPair(fr: String, ar: String, d: Dict) {
        val f = fr.replace(Regex("[-_.,()/]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }.map { latNorm(it).replace(Regex("[^a-z]"), "") }.filter { it.isNotEmpty() && it != "el" && it != "al" }
        val a = ar.replace(Regex("[-_.,()/،]"), " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
        var pairs: List<Pair<String, String>> = emptyList()
        if (f.isNotEmpty() && f.size == a.size) pairs = f.zip(a)
        else if (f.size == 1 && a.isNotEmpty()) pairs = listOf(f[0] to a.joinToString(" "))
        else { val a2 = a.filter { it != "ال" }; if (f.isNotEmpty() && f.size == a2.size) pairs = f.zip(a2) }
        if (pairs.isEmpty() && f.size > 1) {
            val known = f.map { dictAr(it, d) }
            val unk = f.indices.filter { known[it].isEmpty() }
            if (unk.size == 1) {
                var rest = a.joinToString(" ")
                known.forEach { if (it.isNotEmpty()) rest = rest.replace(it, "") }
                rest = rest.replace(Regex("\\s+"), " ").trim()
                if (rest.isNotEmpty()) pairs = listOf(f[unk[0]] to rest)
            }
        }
        pairs.forEach { (w, x) -> if (w.length >= 2 && x.isNotEmpty()) { d.tokens[w] = x; d.cand.remove(w) } }
        if (pairs.isNotEmpty()) d.ver++
    }

    /** تعلّم تلقائي من سجل: أزواج تُعتمد بعد ظهورها مرتين، وتخزين ترجمة الأماكن. */
    fun learn(b: Brd, d: Dict) {
        if (b["review:nameAr"] == "1") return
        val fr = (b["nameFr"] ?: "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        val ar = (b["nameAr"] ?: "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (fr.isNotEmpty() && fr.size == ar.size) fr.forEachIndexed { i, f ->
            val lat = latNorm(f).replace(Regex("[^a-z]"), "")
            if (lat.length < 3 || d.tokens.containsKey(lat) || DICT0.containsKey(lat)) return@forEachIndexed
            val m = d.cand.getOrPut(lat) { LinkedHashMap() }
            m[ar[i]] = (m[ar[i]] ?: 0) + 1
            if (m[ar[i]]!! >= 2) { d.tokens[lat] = ar[i]; d.cand.remove(lat); d.ver++ }
        }
        val frPlace = b["areaFr"].orEmpty().ifEmpty { b["area"].orEmpty() }
        val pk = placeKey(frPlace, d)
        if (pk.isNotEmpty() && !b["areaAr"].isNullOrEmpty()) d.places[pk] = frPlace to b["areaAr"]!!
    }

    /** يملأ الخانات العربية الناقصة من الفرنسية. يعيد true إن تغيّر شيء. الترجمة التقريبية تُعلَّم للمراجعة. */
    fun autoFill(b: Brd, d: Dict): Boolean {
        var changed = false
        listOf(Triple("nameFr", "nameAr", false), Triple("fatherFr", "fatherAr", false), Triple("area", "areaAr", true), Triple("municipality", "municipalityAr", true)).forEach { (f, a, place) ->
            val fr = b[f].orEmpty().ifEmpty { if (f == "area") b["areaFr"].orEmpty() else if (f == "municipality") b["municipalityFr"].orEmpty() else "" }
            if (fr.isEmpty() || isAr(fr)) return@forEach
            val need = b[a].isNullOrEmpty() || b["review:$a"] == "1"
            if (!need) return@forEach
            val t = if (place) translatePlace(fr, d) else translate(fr, d)
            if (t.text.isNotEmpty() && t.text != b[a]) {
                b[a] = t.text
                if (!t.sure) b["review:$a"] = "1" else b.remove("review:$a")
                changed = true
            }
        }
        return changed
    }

    /** يملأ الخانات الناقصة من مربّين آخرين تتفق معلوماتهم (دون تخمين). */
    fun fillAll(all: List<Brd>): Int {
        fun ok(f: String, v: String?): Boolean { val x = (v ?: "").trim(); return x.isNotEmpty() && (if (f.endsWith("Ar")) isAr(x) else !isAr(x)) }
        val pairs = listOf("area" to "areaAr", "areaAr" to "area", "municipality" to "municipalityAr", "municipalityAr" to "municipality", "daira" to "dairaAr", "dairaAr" to "daira",
            "municipality" to "daira", "municipalityAr" to "dairaAr", "area" to "municipality", "areaAr" to "municipalityAr")
        var filled = 0
        repeat(2) {
            for ((src, dst) in pairs) {
                val map = HashMap<String, MutableSet<String>>()
                all.forEach { o ->
                    if (o[src].isNullOrBlank() || !ok(dst, o[dst]) || o["review:$dst"] == "1") return@forEach
                    val k = nb(o[src]); if (k.isEmpty()) return@forEach
                    map.getOrPut(k) { LinkedHashSet() }.add(o[dst]!!.trim())
                }
                all.forEach { b ->
                    val sv = (b[src] ?: "").trim(); if (sv.isEmpty()) return@forEach
                    val g = { x: String -> x.removeSuffix("Ar") }
                    val cross = g(src) != g(dst)
                    if (cross && (!b[g(dst)].isNullOrBlank() || !b[g(dst) + "Ar"].isNullOrBlank())) return@forEach
                    val need = b[dst].isNullOrBlank() || b["review:$dst"] == "1"
                    if (!need) return@forEach
                    val set = map[nb(sv)] ?: return@forEach
                    if (set.size != 1) return@forEach
                    b[dst] = set.first(); b.remove("review:$dst")
                    if (dst == "municipality" && b["municipalityFr"].isNullOrEmpty()) b["municipalityFr"] = b[dst]!!
                    if (dst == "area" && b["areaFr"].isNullOrEmpty()) b["areaFr"] = b[dst]!!
                    filled++
                }
            }
        }
        return filled
    }

    // ---------- تعديل خانة (مثل brSetField) ----------
    /** يعيد عدد المربين الآخرين الذين تحدّثوا بسبب التعلّم. */
    fun setField(b: Brd, k: String, v0: String, all: List<Brd>, d: Dict): Int {
        val v = v0.trim()
        b[k] = v
        b.remove("review:$k")
        if (k == "nameFr" || k == "nameAr") b["name"] = b["nameFr"].orEmpty().ifEmpty { b["nameAr"].orEmpty() }
        if (k == "fatherFr" || k == "fatherAr") b["father"] = b["fatherFr"].orEmpty().ifEmpty { b["fatherAr"].orEmpty() }
        if (k == "municipality") b["municipalityFr"] = v
        if (k == "area") b["areaFr"] = v
        if (k in listOf("nameFr", "fatherFr", "municipality", "area")) autoFill(b, d)
        if (k == "nameAr" && v.isNotEmpty() && !b["nameFr"].isNullOrEmpty()) learnPair(b["nameFr"]!!, v, d)
        if (k == "fatherAr" && v.isNotEmpty() && !b["fatherFr"].isNullOrEmpty()) learnPair(b["fatherFr"]!!, v, d)
        if ((k == "areaAr" || k == "municipalityAr") && v.isNotEmpty()) {
            val fr = if (k == "areaAr") b["areaFr"].orEmpty().ifEmpty { b["area"].orEmpty() } else b["municipalityFr"].orEmpty().ifEmpty { b["municipality"].orEmpty() }
            val pk = placeKey(fr, d)
            if (pk.isNotEmpty()) d.places[pk] = fr to v
        }
        learn(b, d)
        var n = 0
        if (k in listOf("nameFr", "nameAr", "fatherFr", "fatherAr", "area", "areaAr", "municipality", "municipalityAr")) all.forEach { x -> if (x !== b && autoFill(x, d)) n++ }
        return n
    }

    // ---------- قراءة الملفات ----------
    fun csvRows(text0: String): List<List<String>> {
        val text = text0.removePrefix("﻿")
        val first = text.lineSequence().firstOrNull() ?: ""
        val delim = if (first.count { it == ';' } >= first.count { it == ',' }) ';' else ','
        val rows = ArrayList<List<String>>()
        var cur = ArrayList<String>()
        val f = StringBuilder()
        var q = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (q) { if (ch == '"') { if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(ch) }
            else if (ch == '"') q = true
            else if (ch == delim) { cur.add(f.toString()); f.setLength(0) }
            else if (ch == '\n' || ch == '\r') { if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++; cur.add(f.toString()); rows.add(cur); cur = ArrayList(); f.setLength(0) }
            else f.append(ch)
            i++
        }
        if (f.isNotEmpty() || cur.isNotEmpty()) { cur.add(f.toString()); rows.add(cur) }
        return rows
    }

    fun docxTables(bytes: ByteArray): List<List<List<String>>> {
        val d = Docx.open(bytes)
        return d.body.deep("tbl").map { t -> t.rows().map { r -> r.cells().map { clean(it.text()) } } }.filter { it.isNotEmpty() }
    }

    fun xlsxRows(bytes: ByteArray): List<List<String>> {
        val X = xlOpen(bytes)
        val sh = X.sheets[0]
        val l = sh.dom.getElementsByTagName("row")
        val rows = ArrayList<List<String>>()
        for (i in 0 until l.length) {
            val row = l.item(i) as org.w3c.dom.Element
            val ri = (row.getAttribute("r").toIntOrNull() ?: (rows.size + 1)) - 1
            val cells = ArrayList<String>()
            val cs = row.getElementsByTagName("c")
            for (j in 0 until cs.length) {
                val c = cs.item(j) as org.w3c.dom.Element
                val ci = xlColIdx(c.getAttribute("r"))
                while (cells.size <= ci) cells.add("")
                cells[ci] = xlCellText(c, X.sst)
            }
            while (rows.size < ri) rows.add(emptyList())
            rows.add(cells)
        }
        return rows
    }

    fun readTables(bytes: ByteArray, ext: String): List<List<List<String>>> = when (ext.lowercase()) {
        "docx" -> docxTables(bytes)
        "xlsx" -> listOf(xlsxRows(bytes))
        "csv", "txt" -> listOf(csvRows(String(bytes, Charsets.UTF_8)))
        else -> throw DocxError("الصيغ المدعومة: Word (docx) وExcel (xlsx) وCSV")
    }

    fun serialToISO(n0: String): String {
        val n = n0.toDoubleOrNull() ?: return ""
        if (!(n > 20000 && n < 80000)) return ""
        val ms = Math.round((n - 25569) * 86400 * 1000)
        return java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
    }

    fun normDate(v0: String): String {
        val v = westernDigits(v0.trim())
        if (v.isEmpty()) return ""
        if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(v)) return v.take(10)
        val m = Regex("(\\d{1,2})\\s*[/.\\-\\s]\\s*(\\d{1,2})\\s*[/.\\-\\s]\\s*(\\d{4}|\\d{2})(?!\\d)").find(v) ?: return ""
        val dd = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
        var y = m.groupValues[3].toInt()
        if (m.groupValues[3].length == 2) { val cur = java.time.LocalDate.now().year % 100; y += if (y <= cur + 1) 2000 else 1900 }
        if (mo !in 1..12 || dd !in 1..31) return ""
        return "%04d-%02d-%02d".format(y, mo, dd)
    }

    class Cand(val m: Map<String, String>)

    /** يستخرج صفوف المربين من أول جدول فيه عناوين معروفة. */
    fun candidates(tables: List<List<List<String>>>): Pair<List<Cand>, String?> {
        var found = false
        val out = ArrayList<Cand>()
        for (rows in tables) {
            fun fieldsOf(r: List<String>) = r.map { x -> val s = x.replace(Regex("\\s+"), " ").trim(); if (s.isEmpty()) "" else canonicalWordField(s) }
            val hi = rows.indexOfFirst { r -> fieldsOf(r).count { it.isNotEmpty() && it != "number" } >= 3 }
            if (hi < 0 || hi >= 20) continue
            found = true
            val fields = fieldsOf(rows[hi])
            for (i in hi + 1 until rows.size) {
                val r = rows[i].map { it.replace(Regex("\\s+"), " ").trim() }
                if (r.none { it.isNotEmpty() }) continue
                if (r.any { Regex("^(total|totaux|المجموع)$", RegexOption.IGNORE_CASE).matches(it) }) continue
                fun g(f: String): String { val k = fields.indexOf(f); return if (k >= 0) r.getOrElse(k) { "" } else "" }
                val nameRaw = g("lookup").ifEmpty { g("nameFr") }.ifEmpty { g("nameAr") }
                if (!Regex("[A-Za-z\\u00C0-\\u024F\\u0600-\\u06FF]").containsMatchIn(nameRaw)) continue
                val cinDateRaw = g("cinDate")
                out.add(Cand(mapOf(
                    "name" to nameRaw,
                    "nameFr" to g("nameFr").ifEmpty { if (isAr(nameRaw)) "" else nameRaw },
                    "nameAr" to g("nameAr").ifEmpty { if (isAr(nameRaw)) nameRaw else "" },
                    "fatherFr" to g("fatherFr"), "fatherAr" to g("fatherAr"),
                    "area" to g("area"), "areaAr" to g("areaAr"),
                    "municipality" to g("municipality"), "municipalityAr" to g("municipalityAr"),
                    "card" to g("card"), "cin" to g("cin"),
                    "cinDate" to normDate(cinDateRaw).ifEmpty { serialToISO(cinDateRaw) },
                    "daira" to g("daira"),
                )))
            }
        }
        return if (!found) emptyList<Cand>() to "لم أجد جدولاً بعناوين أعمدة معروفة (الاسم، رقم البطاقة…)" else out to null
    }

    class ImportResult(val added: Int, val merged: Int, val doubts: Int, val suggested: Int, val filled: Int, val skipped: Int)

    /** يدمج المرشحين في السجل: يكمّل الموجود ولا يكرر، ويضيف الجديد مع ترجمة الأسماء العربية الناقصة. */
    fun importInto(cands: List<Cand>, all: MutableList<Brd>, d: Dict, newId: () -> String, today: String): ImportResult {
        var added = 0; var merged = 0; var doubts = 0; var sug = 0; var skipped = 0
        val seen = HashSet<String>()
        for (c in cands) {
            val m = c.m
            val nm = m["nameFr"].orEmpty().ifEmpty { m["nameAr"].orEmpty() }.ifEmpty { m["name"].orEmpty() }
            val fileKey = key(tokens(nm, d)) + "#" + (m["cin"] ?: "")
            if (!seen.add(fileKey)) { skipped++; continue }
            val hit = find(nm, all, d, m["cin"].orEmpty(), m["card"].orEmpty(), listOf(m["fatherFr"].orEmpty(), m["fatherAr"].orEmpty()))
            val base = mapOf(
                "name" to m["nameFr"].orEmpty().ifEmpty { m["name"].orEmpty() }, "nameAr" to m["nameAr"].orEmpty(), "nameFr" to m["nameFr"].orEmpty(),
                "father" to m["fatherFr"].orEmpty().ifEmpty { m["fatherAr"].orEmpty() }, "fatherAr" to m["fatherAr"].orEmpty(), "fatherFr" to m["fatherFr"].orEmpty(),
                "municipality" to m["municipality"].orEmpty().ifEmpty { m["municipalityAr"].orEmpty() }, "municipalityAr" to m["municipalityAr"].orEmpty(), "municipalityFr" to m["municipality"].orEmpty(),
                "area" to m["area"].orEmpty().ifEmpty { m["areaAr"].orEmpty() }, "areaAr" to m["areaAr"].orEmpty(), "areaFr" to m["area"].orEmpty(),
                "card" to m["card"].orEmpty(), "cin" to m["cin"].orEmpty(), "cinDate" to m["cinDate"].orEmpty(), "daira" to m["daira"].orEmpty(),
            )
            if (hit != null && (hit.kind == "cin" || hit.kind == "exact" || hit.kind == "high")) {
                val b = hit.b
                base.forEach { (k, v) -> if (v.isNotEmpty() && b[k].isNullOrBlank() && !(k.endsWith("Ar") && !isAr(v))) b[k] = v }
                autoFill(b, d); learn(b, d); merged++
                continue
            }
            val obj: Brd = LinkedHashMap()
            obj["id"] = newId()
            base.forEach { (k, v) -> if (v.isNotEmpty()) obj[k] = v }
            obj["notes"] = "مستورد من ملف"; obj["createdAt"] = today; obj["updatedAt"] = today
            if (autoFill(obj, d)) sug++
            if (hit != null) { obj["doubt"] = hit.b["id"].orEmpty() + ":" + Math.round(hit.score * 100); doubts++ }
            if (obj["areaAr"].isNullOrEmpty()) placeAr(obj["area"].orEmpty(), d).let { if (it.isNotEmpty()) obj["areaAr"] = it }
            learn(obj, d)
            all.add(obj); added++
        }
        val filled = fillAll(all)
        return ImportResult(added, merged, doubts, sug, filled, skipped)
    }
}
