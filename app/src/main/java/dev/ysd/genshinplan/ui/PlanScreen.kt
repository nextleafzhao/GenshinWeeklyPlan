@file:OptIn(ExperimentalMaterial3Api::class)

package dev.ysd.genshinplan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ysd.genshinplan.R
import dev.ysd.genshinplan.data.Character
import dev.ysd.genshinplan.data.PlanEntry
import dev.ysd.genshinplan.data.PlanSection
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 筛选项顺序与网页端保持一致，避免两端同一份数据出现不同排序。 */
private val ELEMENT_ORDER = listOf("Anemo", "Geo", "Electro", "Dendro", "Hydro", "Pyro", "Cryo")

/** 武器筛选项同样与网页端一致；顺序决定 FilterChip 的排列。 */
private val WEAPON_ORDER = listOf("Sword", "Claymore", "Polearm", "Bow", "Catalyst")

/** 数据里只存英文枚举；未知值回落到最后一个图标，避免卡片出现空位。 */
private fun elementIcon(element: String): Int = when (element) {
    "Anemo" -> R.drawable.element_anemo
    "Geo" -> R.drawable.element_geo
    "Electro" -> R.drawable.element_electro
    "Dendro" -> R.drawable.element_dendro
    "Hydro" -> R.drawable.element_hydro
    "Pyro" -> R.drawable.element_pyro
    else -> R.drawable.element_cryo
}

/** 未知武器类型会落到法器图标；新增类型时需要在这里补分支。 */
private fun weaponIcon(weapon: String): Int = when (weapon) {
    "Sword" -> R.drawable.weapon_sword
    "Claymore" -> R.drawable.weapon_claymore
    "Polearm" -> R.drawable.weapon_polearm
    "Bow" -> R.drawable.weapon_bow
    else -> R.drawable.weapon_catalyst
}

@Composable
fun PlanApp(viewModel: PlanViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val assets = LocalContext.current.assets
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 筛选、角色行、显示名都在数据或语言变化时重算，滚动时直接复用。
    val visible = remember(state.characters, state.weapons, state.elements) { state.visibleCharacters }
    val rows = remember(visible) { visible.chunked(4) }
    val selectedSet = remember(state.selected) { state.selected.toSet() }
    val names = remember(state.characters, state.lang) {
        state.characters.associate { it.key to it.name.pick(state.lang) }
    }
    // 0 状态带 / 1 筛选 / 2 计数 / 角色网格 / 已选 / 一周计划 / 说明
    val planIndex = 4 + maxOf(1, rows.size)

    // 计划卡进入视口前 25%，或已经滚到底时，悬浮按钮切成“回顶部”。
    val atPlan by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val plan = info.visibleItemsInfo.firstOrNull { it.key == "plan" }
            plan != null && (plan.offset <= info.viewportSize.height * 0.25f || !listState.canScrollForward)
        }
    }

    LaunchedEffect(Unit) {
        // 只在首次进入时读 assets，避免重组或旋转屏幕时重复加载。
        if (state.loading) viewModel.load()
    }
    LaunchedEffect(state.characters) {
        // 启动后后台解码全部头像，筛选切换和滚动直接命中缓存。
        if (state.characters.isNotEmpty()) AvatarLoader.preload(assets, state.characters.map { it.id })
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        Scaffold(
            containerColor = scheme.background,
            topBar = {
                AppHeader(
                    title = if (state.loading) "" else viewModel.t("app.title"),
                    lang = state.lang,
                    onLang = viewModel::setLanguage,
                )
            },
        ) { inner ->
            when {
                state.loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                state.error != null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.error!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "status", contentType = "status") {
                            StatusBanner(
                                text = viewModel.t("status.synced", mapOf("version" to state.versionLabel)),
                                note = viewModel.t("status.versionNote"),
                            )
                        }

                        item(key = "filters", contentType = "filters") {
                            FiltersCard(
                                weapons = state.weapons,
                                elements = state.elements,
                                weaponLabel = viewModel.t("filter.weapon"),
                                elementLabel = viewModel.t("filter.element"),
                                weaponOptions = WEAPON_ORDER.map { it to viewModel.t("weaponType.$it") },
                                elementOptions = ELEMENT_ORDER.map { it to viewModel.t("element.$it") },
                                onWeapon = viewModel::toggleWeapon,
                                onElement = viewModel::toggleElement,
                            )
                        }

                        item(key = "count", contentType = "count") {
                            val count = visible.size
                            val total = state.characters.size
                            Text(
                                text = if (state.hasFilters) viewModel.t("roster.filtered", mapOf("shown" to "$count", "total" to "$total"))
                                else viewModel.t("roster.count", mapOf("count" to "$total")),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                        }

                        if (rows.isEmpty()) {
                            item(key = "empty", contentType = "empty") {
                                Text(
                                    text = viewModel.t("roster.empty"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                )
                            }
                        } else {
                            items(count = rows.size, key = { "row-$it" }, contentType = { "character-row" }) { index ->
                                CharacterRow(
                                    characters = rows[index],
                                    selected = selectedSet,
                                    names = names,
                                    assets = assets,
                                    onToggle = viewModel::toggleCharacter,
                                )
                            }
                        }

                        item(key = "selected", contentType = "selected") {
                            SelectedCard(
                                selected = state.selected,
                                characters = state.characters,
                                names = names,
                                title = viewModel.t("selection.title"),
                                emptyText = viewModel.t("selection.empty"),
                                removeLabelTemplate = viewModel.t("selection.remove"),
                                assets = assets,
                                onRemove = viewModel::toggleCharacter,
                            )
                        }

                        item(key = "plan", contentType = "plan") {
                            PlanCard(state = state, viewModel = viewModel)
                        }

                        item(key = "notes", contentType = "notes") {
                            NotesCard(
                                title = viewModel.t("notes.title"),
                                notes = listOf("intro", "specialty", "common", "weekly", "weekdays", "trainingPlan")
                                    .map { viewModel.t("notes.$it") },
                            )
                        }
                    }
                }
            }
        }

        if (!state.loading && state.error == null) {
            ScrollFab(
                atPlan = atPlan,
                label = viewModel.t(if (atPlan) "fab.toTop" else "fab.toPlan"),
                onClick = {
                    scope.launch {
                        // 长距离跳转不做逐项滚动动画，避免途中反复组合大量角色卡片。
                        listState.scrollToItem(if (atPlan) 0 else planIndex)
                    }
                },
                widthPx = widthPx,
                heightPx = heightPx,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
    }
}

/** 英文标题通常更长，超过 18 个字符时降一级字号，避免和语言切换按钮挤在一起。 */
@Composable
private fun AppHeader(title: String, lang: String, onLang: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .heightIn(min = 64.dp)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = if (title.length > 18) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
            LanguageSwitch(lang = lang, onLang = onLang)
        }
    }
}

@Composable
private fun LanguageSwitch(lang: String, onLang: (String) -> Unit) {
    // 语言代码必须与 Localizer.SUPPORTED 对应，否则 setLanguage 会回落到中文。
    val options = listOf("zh-CN" to "中文", "en-US" to "EN")
    SingleChoiceSegmentedButtonRow {
        options.forEachIndexed { index, (code, label) ->
            SegmentedButton(
                selected = lang == code,
                onClick = { onLang(code) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                icon = {},
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun StatusBanner(text: String, note: String) {
    // note 只作为无障碍说明，不在界面上重复显示，避免横幅过长。
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = note },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("✓", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun FiltersCard(
    weapons: Set<String>,
    elements: Set<String>,
    weaponLabel: String,
    elementLabel: String,
    weaponOptions: List<Pair<String, String>>,
    elementOptions: List<Pair<String, String>>,
    onWeapon: (String) -> Unit,
    onElement: (String) -> Unit,
) {
    SectionCard {
        Text(
            text = weaponLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FilterFlow(
            options = weaponOptions,
            selected = weapons,
            icon = ::weaponIcon,
            onToggle = onWeapon,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = elementLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        FilterFlow(
            options = elementOptions,
            selected = elements,
            icon = ::elementIcon,
            onToggle = onElement,
        )
    }
}

@Composable
private fun FilterFlow(
    options: List<Pair<String, String>>,
    selected: Set<String>,
    icon: (String) -> Int,
    onToggle: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((value, text) in options) {
            FilterChip(
                selected = selected.contains(value),
                onClick = { onToggle(value) },
                label = { Text(text) },
                leadingIcon = {
                    Image(
                        painter = painterResource(icon(value)),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

/** 固定 4 列；最后一行不足 4 人时用等宽占位，卡片不会被拉宽。 */
@Composable
private fun CharacterRow(
    characters: List<Character>,
    selected: Set<String>,
    names: Map<String, String>,
    assets: android.content.res.AssetManager,
    onToggle: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (character in characters) {
            CharacterCard(
                character = character,
                name = names[character.key].orEmpty(),
                pressed = selected.contains(character.key),
                assets = assets,
                onToggle = { onToggle(character.key) },
                modifier = Modifier.weight(1f),
            )
        }
        repeat(4 - characters.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun CharacterCard(
    character: Character,
    name: String,
    pressed: Boolean,
    assets: android.content.res.AssetManager,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 选中态同时改容器色和描边，浅色/深色模式下都能看出区别。
    val scheme = MaterialTheme.colorScheme
    val avatar = rememberAvatar(assets, character.id)
    Card(
        onClick = onToggle,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (pressed) scheme.secondaryContainer else scheme.surfaceContainerLow,
        ),
        border = if (pressed) BorderStroke(1.dp, scheme.primary) else null,
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(scheme.surfaceContainerHighest),
            ) {
                if (avatar != null) {
                    Image(
                        bitmap = avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Surface(
                    color = scheme.surface.copy(alpha = 0.92f),
                    shape = CircleShape,
                    modifier = Modifier
                        .padding(4.dp)
                        .size(18.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(elementIcon(character.element)),
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = if (pressed) scheme.onSecondaryContainer else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SelectedCard(
    selected: List<String>,
    characters: List<Character>,
    names: Map<String, String>,
    title: String,
    emptyText: String,
    removeLabelTemplate: String,
    assets: android.content.res.AssetManager,
    onRemove: (String) -> Unit,
) {
    SectionCard {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (selected.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SelectedRow(
                characters = selected.mapNotNull { key -> characters.firstOrNull { it.key == key } },
                names = names,
                assets = assets,
                removeLabelTemplate = removeLabelTemplate,
                onRemove = onRemove,
            )
        }
    }
}

@Composable
private fun SelectedRow(
    characters: List<Character>,
    names: Map<String, String>,
    assets: android.content.res.AssetManager,
    removeLabelTemplate: String,
    onRemove: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (character in characters) {
            val avatar = rememberAvatar(assets, character.id)
            InputChip(
                selected = true,
                onClick = { onRemove(character.key) },
                label = {
                    Text(
                        text = names[character.key].orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                avatar = {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest),
                    ) {
                        if (avatar != null) {
                            Image(
                                bitmap = avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                modifier = Modifier.semantics {
                    contentDescription = removeLabelTemplate.replace("{name}", character.name.zh)
                },
            )
        }
    }
}

/** 四类材料 + 周历 + 三个显示开关；材料与秘境解析在 PlanService 里完成。 */
@Composable
private fun PlanCard(state: UiState, viewModel: PlanViewModel) {
    val plan = state.plan
    val scheme = MaterialTheme.colorScheme
    SectionCard {
        Text(
            text = viewModel.t("plan.title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = scheme.outlineVariant)
        Spacer(Modifier.height(8.dp))

        if (state.selected.isEmpty() || plan == null) {
            Text(
                text = viewModel.t("plan.empty"),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
            )
        } else {
            for (section in plan.sections) {
                PlanRow(viewModel.t("plan.sections." + section.id), section, state, viewModel)
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = scheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            for (day in plan.days) {
                PlanLine(
                    label = viewModel.t("plan.weekdays." + day.day),
                    emptyText = viewModel.t("plan.none"),
                    isEmpty = day.entries.isEmpty(),
                ) {
                    day.entries.forEachIndexed { index, entry ->
                        val detail = if (state.showAnnotations) dev.ysd.genshinplan.data.PlanService.detailText(entry) else ""
                        EntryText(
                            entry = entry,
                            showContributors = state.showContributors,
                            detail = detail,
                            suffix = if (index < day.entries.lastIndex) "、" else "",
                            detailColor = scheme.tertiary,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = scheme.outlineVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToggleChip(viewModel.t("plan.showContributors"), state.showContributors, viewModel::toggleContributors)
            ToggleChip(viewModel.t("plan.showAnnotations"), state.showAnnotations, viewModel::toggleAnnotations)
            ToggleChip(viewModel.t("plan.showLocators"), state.showLocators, viewModel::toggleLocators)
        }
    }
}

@Composable
private fun PlanRow(label: String, section: PlanSection, state: UiState, viewModel: PlanViewModel) {
    PlanLine(label = label, emptyText = viewModel.t("plan.none"), isEmpty = section.entries.isEmpty()) {
        section.entries.forEachIndexed { index, entry ->
            val locators = if (state.showLocators) viewModel.locatorNames(entry) else ""
            EntryText(
                entry = entry,
                showContributors = state.showContributors,
                detail = locators,
                suffix = if (index < section.entries.lastIndex) "、" else "",
                detailColor = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
}

/** 左侧固定宽度标签，右侧 FlowRow 自动换行，避免长材料名把行撑出屏幕。 */
@Composable
private fun PlanLine(
    label: String,
    emptyText: String,
    isEmpty: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        if (isEmpty) {
            Text(text = emptyText, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        } else {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun EntryText(
    entry: PlanEntry,
    showContributors: Boolean,
    detail: String,
    suffix: String,
    detailColor: Color,
) {
    // detail 显示秘境或定位角色；贡献者用括号小字，suffix 负责条目之间的顿号。
    val scheme = MaterialTheme.colorScheme
    val contributorStyle = SpanStyle(
        color = scheme.onSurfaceVariant,
        fontSize = MaterialTheme.typography.labelSmall.fontSize,
    )
    // 滚动时复用已构建的 AnnotatedString，避免每帧重新拼贡献者文本。
    val body = remember(entry.text, entry.contributors, showContributors, contributorStyle) {
        buildAnnotatedString {
            append(entry.text)
            if (showContributors && entry.contributors.isNotEmpty()) {
                withStyle(contributorStyle) {
                    append(" [")
                    append(entry.contributors.joinToString("、"))
                    append("]")
                }
            }
        }
    }
    Column {
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.labelSmall, color = detailColor)
        }
        Row {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
            if (suffix.isNotEmpty()) {
                Text(suffix, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * 可拖动的双向悬浮按钮：计划区可见时回顶部，否则跳到计划区。
 * 位置用绝对 offset 保存，点击与拖动共用同一个节点。
 */
@Composable
private fun ScrollFab(
    atPlan: Boolean,
    label: String,
    onClick: () -> Unit,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val sizePx = with(density) { 56.dp.toPx() }
    // 初始停在筛选卡右侧的空白区，避免启动时压住角色卡；屏幕尺寸变化时重置。
    val margin = with(density) { 24.dp.toPx() }
    val minY = with(density) { 96.dp.toPx() }
    val maxX = (widthPx - sizePx).coerceAtLeast(0f)
    // 分屏或窗口很矮时，下界跟着可视高度收回，避免出现 min > max 的非法区间。
    val maxY = (heightPx - sizePx - minY / 4).coerceAtLeast(0f)
    val minTop = minOf(minY, maxY)
    val start = Offset(
        x = (widthPx - sizePx - margin).coerceIn(0f, maxX),
        y = with(density) { 360.dp.toPx() }.coerceIn(minTop, maxY),
    )
    var position by remember(widthPx, heightPx) { mutableStateOf(start) }
    val shape = RoundedCornerShape(16.dp)
    val iconColor = MaterialTheme.colorScheme.onPrimaryContainer

    // 不要改用 Modifier.shadow：当前 Compose/设备组合会在按钮中心渲染浅色方块。
    // 高程用 1dp 描边表达，既保留层次，也不会出现白块。
    Box(
        modifier = modifier
            .offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
            .size(56.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
            .border(1.dp, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f), shape)
            .drawBehind {
                // 箭头直接画在 56dp 容器上，避免额外 24dp 子节点；方向随 atPlan 翻转。
                val stroke = 2.2.dp.toPx()
                val centerX = size.width / 2f
                val tipY = if (atPlan) size.height * 0.38f else size.height * 0.62f
                val endY = if (atPlan) size.height * 0.54f else size.height * 0.46f
                val halfWidth = size.width * 0.13f
                drawLine(
                    color = iconColor,
                    start = Offset(centerX - halfWidth, endY),
                    end = Offset(centerX, tipY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = iconColor,
                    start = Offset(centerX, tipY),
                    end = Offset(centerX + halfWidth, endY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
            .pointerInput(widthPx, heightPx) {
                // pointerInput 放在 clickable 外层：拖动时消费事件，轻点仍会落到 clickable。
                detectDragGestures { change, delta ->
                    change.consume()
                    position = Offset(
                        x = (position.x + delta.x).coerceIn(0f, maxX),
                        // 顶部留出 96dp，底部留出四分之一边距，按钮不会拖出屏幕外。
                        y = (position.y + delta.y).coerceIn(minTop, maxY),
                    )
                }
            }
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // 图形由外层 drawBehind 绘制，这里不放置子节点。
    }
}

@Composable
private fun ToggleChip(text: String, pressed: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = pressed,
        onClick = onClick,
        label = { Text(text) },
    )
}

/** 使用说明默认折叠，避免首屏被长文案占满。 */
@Composable
private fun NotesCard(title: String, notes: List<String>) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    SectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = if (open) "－" else "＋",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
            )
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            for (note in notes) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
    }
}
