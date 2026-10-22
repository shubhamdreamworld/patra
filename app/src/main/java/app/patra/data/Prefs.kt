package app.patra.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { System, Light, Dark }
enum class SortOrder { Newest, Oldest, NameAz, NameZa, Largest }
enum class PageSize { Auto, A4, Letter }

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val sort: SortOrder = SortOrder.Newest,
    val grid: Boolean = true,
    val autoOcr: Boolean = true,
    val pageSize: PageSize = PageSize.Auto,
    val searchablePdf: Boolean = true,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("patra", Context.MODE_PRIVATE)
    private val _s = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _s

    private fun read() = Settings(
        theme = enumOr(sp.getString("theme", null), ThemeMode.System),
        sort = enumOr(sp.getString("sort", null), SortOrder.Newest),
        grid = sp.getBoolean("grid", true),
        autoOcr = sp.getBoolean("autoOcr", true),
        pageSize = enumOr(sp.getString("pageSize", null), PageSize.Auto),
        searchablePdf = sp.getBoolean("searchablePdf", true),
    )

    fun update(f: (Settings) -> Settings) {
        val n = f(_s.value)
        sp.edit()
            .putString("theme", n.theme.name).putString("sort", n.sort.name).putBoolean("grid", n.grid)
            .putBoolean("autoOcr", n.autoOcr).putString("pageSize", n.pageSize.name)
            .putBoolean("searchablePdf", n.searchablePdf)
            .apply()
        _s.value = n
    }

    private inline fun <reified E : Enum<E>> enumOr(v: String?, d: E): E =
        runCatching { enumValueOf<E>(v ?: return d) }.getOrDefault(d)
}
