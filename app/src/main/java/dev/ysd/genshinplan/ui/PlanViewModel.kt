package dev.ysd.genshinplan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import dev.ysd.genshinplan.data.Bilingual
import dev.ysd.genshinplan.data.Character
import dev.ysd.genshinplan.data.Issue
import dev.ysd.genshinplan.data.Localizer
import dev.ysd.genshinplan.data.Plan
import dev.ysd.genshinplan.data.PlanService
import dev.ysd.genshinplan.data.Repository
import dev.ysd.genshinplan.data.SelectionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** 空筛选集合表示不过滤；plan 在选角或语言变化时整体重建。 */
data class UiState(
    val loading: Boolean = true,
    val error: String? = null,
    val lang: String = Localizer.ZH,
    val characters: List<Character> = emptyList(),
    val selected: List<String> = emptyList(),
    val weapons: Set<String> = emptySet(),
    val elements: Set<String> = emptySet(),
    val showContributors: Boolean = false,
    val showAnnotations: Boolean = false,
    val showLocators: Boolean = false,
    val plan: Plan? = null,
    val versionLabel: String = "",
    val issues: List<Issue> = emptyList(),
) {
    val visibleCharacters: List<Character>
        get() = characters.filter { character ->
            (weapons.isEmpty() || weapons.contains(character.weaponType)) &&
                (elements.isEmpty() || elements.contains(character.element))
        }

    val hasFilters: Boolean get() = weapons.isNotEmpty() || elements.isNotEmpty()
}

class PlanViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SelectionStore(application)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var repository: Repository? = null
    private var localizer: Localizer? = null

    private data class LoadedData(
        val repository: Repository,
        val localizer: Localizer,
        val restored: SelectionStore.Result,
    )

    fun t(key: String, vars: Map<String, String> = emptyMap()): String =
        localizer?.t(key, vars) ?: key

    fun pick(value: Bilingual): String = value.pick(_state.value.lang)

    fun locatorNames(entry: dev.ysd.genshinplan.data.PlanEntry): String {
        val repo = repository ?: return ""
        return PlanService.locatorText(repo, entry, _state.value.lang)
    }

    suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        try {
            // JSON 解析、语言包和存档读取都放到 IO，首帧只负责显示加载态。
            val loaded = withContext(Dispatchers.IO) {
                val assets = getApplication<Application>().assets
                val repo = Repository.load(assets)
                val localizer = Localizer.load(assets, Localizer.ZH)
                val restored = store.load(repo.characters.map { it.key }.toSet())
                LoadedData(repo, localizer, restored)
            }
            repository = loaded.repository
            localizer = loaded.localizer

            val selected = loaded.restored.characters.filter { loaded.repository.character(it) != null }
            _state.value = UiState(
                loading = false,
                lang = loaded.localizer.lang,
                characters = loaded.repository.roster,
                selected = selected,
                versionLabel = loaded.repository.configVersionLabel(loaded.localizer.lang),
                issues = loaded.repository.issues,
                plan = PlanService.build(loaded.repository, selected, loaded.localizer.lang),
            )
        } catch (error: Exception) {
            _state.value = _state.value.copy(loading = false, error = error.message ?: error.toString())
        }
    }

    fun setLanguage(lang: String) {
        val repo = repository ?: return
        // 语言包按需加载；不在支持列表里的代码统一回落到中文。
        val next = if (Localizer.SUPPORTED.contains(lang)) lang else Localizer.ZH
        val loaded = try {
            Localizer.load(getApplication<Application>().assets, next)
        } catch (error: Exception) {
            return
        }
        localizer = loaded
        val actual = loaded.lang
        _state.value = _state.value.copy(
            lang = actual,
            versionLabel = repo.configVersionLabel(actual),
            plan = PlanService.build(repo, _state.value.selected, actual),
        )
    }

    fun toggleCharacter(key: String) {
        val repo = repository ?: return
        val selected = _state.value.selected.toMutableList()
        if (!selected.remove(key)) selected.add(key)
        // 选角立即落盘并重建计划，避免进程被杀后丢失。
        store.save(selected)
        _state.value = _state.value.copy(
            selected = selected,
            plan = PlanService.build(repo, selected, _state.value.lang),
        )
    }

    fun toggleWeapon(value: String) {
        // 武器/元素筛选只影响 visibleCharacters，不写盘，也不重建计划。
        val weapons = _state.value.weapons.toMutableSet()
        if (!weapons.remove(value)) weapons.add(value)
        _state.value = _state.value.copy(weapons = weapons)
    }

    fun toggleElement(value: String) {
        val elements = _state.value.elements.toMutableSet()
        if (!elements.remove(value)) elements.add(value)
        _state.value = _state.value.copy(elements = elements)
    }

    fun toggleContributors() {
        _state.value = _state.value.copy(showContributors = !_state.value.showContributors)
    }

    fun toggleAnnotations() {
        _state.value = _state.value.copy(showAnnotations = !_state.value.showAnnotations)
    }

    fun toggleLocators() {
        _state.value = _state.value.copy(showLocators = !_state.value.showLocators)
    }
}
