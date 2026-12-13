import com.vetassistant.app.core.*
import java.io.File

fun main() {
    val bytes = File("/tmp/kt/t/tpl.docx").readBytes()
    val a = analyzeDocx(Docx.open(bytes))
    println("kind=${a.kind} cols=${a.columns.map { it.field }} cap=${a.capacity} total=${a.hasTotalRow} pages=${a.pages} warn=${a.warnings}")
    val cols = a.columns
    fun idx(f: String) = cols.first { it.field == f }.i
    val parts = listOf(
        PartInput(1, 2026, "2026-06-01", "2026-06-15", "2026-06-15", 0,
            listOf(mapOf(idx("lookup") to "بن علي محمد", idx("sheep") to "10", idx("ewes") to "6"),
                   mapOf(idx("lookup") to "Ahmed Y", idx("sheep") to "5", idx("ewes") to "5")),
            mapOf(idx("sheep") to 15L, idx("ewes") to 11L)),
        PartInput(2, 2026, "2026-06-01", "2026-06-15", "2026-06-15", 2,
            listOf(mapOf(idx("lookup") to "Third", idx("sheep") to "7", idx("ewes") to "1")),
            mapOf(idx("sheep") to 7L, idx("ewes") to 1L)),
    )
    val out = buildPartials(bytes, cols, DocCfg(vet = "Dr Test", avn = "999", municipality = "الأغواط", wilaya = "Laghouat"), parts)
    File("/tmp/kt/t/out.docx").writeBytes(out)
    println("written ${out.size}")
}
