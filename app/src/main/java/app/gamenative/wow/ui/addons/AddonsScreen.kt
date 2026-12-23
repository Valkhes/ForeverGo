package app.gamenative.wow.ui.addons

import kotlinx.coroutines.launch
import app.gamenative.wow.ui.LocalHeroBleed
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.focusable
import androidx.compose.foundation.ScrollState
import java.io.File
import androidx.compose.ui.unit.Dp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import android.icu.text.CompactDecimalFormat
import java.util.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.interaction.MutableInteractionSource

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.addons.AddonFlavor
import app.gamenative.wow.addons.AddonListing
import app.gamenative.wow.addons.ProviderIds
import app.gamenative.wow.product.GameVersion
import app.gamenative.wow.ui.components.Links
import app.gamenative.wow.addons.AddonCategory
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.FwLink
import app.gamenative.wow.ui.LauncherController
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.ArtImage
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwProgress
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.addons.provider.RemoteFile
import app.gamenative.wow.addons.provider.RemoteAddon
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwTab
import app.gamenative.wow.ui.components.FwTabs
import app.gamenative.wow.ui.components.FwField
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.components.keepFocus
import app.gamenative.wow.ui.components.fwTabsRange
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.keepInnerFocus

@Composable
fun AddonsRoute(launcher: LauncherController, addons: AddonsController?, onBack: () -> Unit, onOpenFiles: () -> Unit = {}) {
    if (addons != null) return AddonsScreen(addons, onBack)
    Column(Modifier.fillMaxSize()) {
        FwTopBar(stringResource(R.string.fw_addons))

        EmptyNote(stringResource(R.string.fw_addons_require_game, launcher.version.displayName)) {
            FwButton(stringResource(R.string.fw_files), onOpenFiles, icon = FwIcons.Files, small = true)
        }
    }
}

/** The addon browser. On the rail, hardware Back pops and this screen draws no back button. */
@Composable
fun AddonsScreen(c: AddonsController, onBack: () -> Unit) {
    var showUrlDialog by remember { mutableStateOf(false) }
    LaunchedEffect(c) { if (c.installed == null) c.refreshInstalled() }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) c.installFromFile(uri)
    }
    // Some file managers label zips as generic binary files, so that type is offered too.
    val pickZip = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
    var stripHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val stripClearance = if (c.jobs.isNotEmpty()) with(density) { stripHeightPx.toDp() } + 12.dp else 0.dp
    val group = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val rowFocus = remember { FocusRequester() }
    // Where list and details don't fit beside each other, the details are a page of their own.
    var detailOpen by remember { mutableStateOf(false) }
    // Another list starts at its top, and stays there when rows arrive above the first one, until the player scrolls.
    var atTop by remember { mutableStateOf(true) }
    LaunchedEffect(listState) { snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> if (!scrolling) atTop = !listState.canScrollBackward } }
    LaunchedEffect(c.mode, c.category, c.query) { listState.scrollToItem(0) }
    LaunchedEffect(c.recommendedMissing, c.listings.firstOrNull()?.remote?.projectId) { if (atTop) listState.scrollToItem(0) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val page = c.selected.takeIf { detailOpen && !wide }
        val closeDetail = { detailOpen = false }
        BackHandler(page != null, closeDetail)
        // Back on the list, a controller is on the addon it opened.
        var opened by remember { mutableStateOf(false) }
        LaunchedEffect(page != null) {
            if (page == null && opened) runCatching { rowFocus.requestFocus() }
            opened = page != null
        }
        Column(Modifier.fillMaxSize().padding(bottom = stripClearance).keepFocus(group)) {
            if (page != null) {
                DetailPage(c, page, closeDetail)
                return@Column
            }
            AddonsBar(c, wide) { showUrlDialog = true }

            FilterRow(c)

            (c.working ?: c.message)?.let {
                Text(it, style = Fw.Data.copy(color = if (c.working != null) Fw.Link else Fw.Ash), modifier = Modifier.padding(start = 21.dp, end = 21.dp, bottom = 8.dp))
            }

            val listing = c.selected
            if (!wide || listing == null || c.loading) {
                AddonList(c, listState, rowFocus, wide, Modifier.weight(1f).fillMaxWidth(), onOpen = { detailOpen = true })
                return@Column
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                AddonList(c, listState, rowFocus, wide, Modifier.weight(1.04f).fillMaxHeight(), onOpen = {})

                Box(Modifier.width(1.dp).fillMaxHeight().padding(bottom = 12.dp).background(Fw.Rule))

                Detail(c, listing, Modifier.weight(1f).fillMaxHeight().padding(start = 19.dp, top = 4.dp, end = 21.dp, bottom = 12.dp))
            }
        }

        if (c.jobs.isNotEmpty()) {
            JobStrip(
                c,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 21.dp, end = 21.dp, bottom = 12.dp)
                    .onSizeChanged { stripHeightPx = it.height },
            )
        }
    }

    if (showUrlDialog) {
        var url by remember { mutableStateOf("") }
        val install = {
            showUrlDialog = false
            c.installFromUrl(url)
        }
        FwDialog(
            title = stringResource(R.string.fw_add_an_addon),
            message = stringResource(R.string.fw_add_addon_explanation),
            confirm = stringResource(R.string.fw_install),
            onConfirm = install,
            onDismiss = { showUrlDialog = false },
            wide = true,
            confirmEnabled = url.isNotBlank(),
        ) {
            FwField(
                value = url,
                onValueChange = { url = it },
                placeholder = stringResource(R.string.fw_link),
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            )

            FwButton(stringResource(R.string.fw_choose_a_zip_file), {
                showUrlDialog = false
                pickZip()
            }, kind = FwButtonKind.Ghost, enabled = c.working == null, icon = FwIcons.Files, small = true)
        }
    }
}

@Composable
private fun AddonsBar(c: AddonsController, wide: Boolean, onAdd: () -> Unit) {
    val browse = c.mode == AddonsController.Mode.BROWSE
    val tabs = listOf(FwTab(stringResource(R.string.fw_installed), count = c.installed?.size?.toString() ?: "…"), FwTab(stringResource(R.string.fw_browse)))
    val room = fwTabsRange(tabs).first
    val pick = { index: Int -> c.switchMode(if (index == 0) AddonsController.Mode.INSTALLED else AddonsController.Mode.BROWSE) }
    FwTopBar(
        stringResource(R.string.fw_addons),
        gap = 12.dp,
        middle = {
            if (!wide) return@FwTopBar FwTabs(tabs, if (browse) 1 else 0, pick, Modifier.weight(1f))
            FwTabs(tabs, if (browse) 1 else 0, pick, Modifier.width(room))

            SearchField(c, Modifier.weight(1f).padding(start = 18.dp, end = 9.dp))
        },
    ) {
        UpdateAllButton(c)

        if (wide) AddAddonButton(onAdd)
    }
    if (wide) return
    Row(Modifier.fillMaxWidth().padding(start = 21.dp, end = 21.dp, top = 3.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        SearchField(c, Modifier.weight(1f))

        AddAddonButton(onAdd)
    }
}

@Composable
private fun SearchField(c: AddonsController, modifier: Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    FwField(
        value = c.query,
        onValueChange = c::search,
        placeholder = stringResource(R.string.fw_search_version_addons, c.version.displayName),
        modifier = modifier,
        leading = FwIcons.Search,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are already there; they only need the room.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        drawn = 36.dp,
    ) {
        if (c.query.isNotEmpty()) ClearButton { c.search("") }
    }
}

/** As high as the field is drawn; a finger still gets 48 dp. */
@Composable
private fun ClearButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(28.dp).fwFocus(interaction, Fw.ButtonShape, lift = false).clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(FwIcons.Close, contentDescription = stringResource(R.string.fw_clear), tint = Fw.Ash, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun UpdateAllButton(c: AddonsController) {
    val count = c.updates?.takeIf { it > 0 } ?: return
    FwButton(stringResource(R.string.fw_update_all_count, count), c::updateAll, kind = FwButtonKind.Ghost, enabled = c.jobs.values.none { it.active && it.update }, small = true)
}

@Composable
private fun AddAddonButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp)
            .fwFocus(interaction, Fw.ButtonShape, lift = false)
            .background(Fw.Action, Fw.ButtonShape)
            .border(1.dp, Fw.ActionLine, Fw.ButtonShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(FwIcons.Add, contentDescription = stringResource(R.string.fw_add_addon), tint = Fw.OnAction, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun FilterRow(c: AddonsController) {
    // The row runs on behind the camera; at its ends the chips still stop clear of it.
    val (left, right) = LocalHeroBleed.current
    Row(
        Modifier
            .padding(top = 3.dp, bottom = 5.dp)
            .layout { measurable, constraints ->
                val (l, r) = left.roundToPx() to right.roundToPx()
                val placeable = measurable.measure(constraints.offset(horizontal = l + r))
                layout((placeable.width - l - r).coerceAtLeast(0), placeable.height) { placeable.place(-l, 0) }
            }
            .horizontalScroll(rememberScrollState())
            .keepInnerFocus()
            .absolutePadding(left = 21.dp + left, right = 21.dp + right),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FwChip(stringResource(R.string.fw_all_categories), c.category == null, { c.selectCategory(null) })

        AddonCategory.entries.forEach { category -> FwChip(categoryLabel(category), c.category == category, { c.selectCategory(category) }) }
    }
}

/** One card for Forever Smart Graphics while it isn't installed; installs through the same job strip as a list row. */
@Composable
private fun RecommendedCard(c: AddonsController) {
    val job = c.recommendedJob
    FwSettingRow(
        title = stringResource(R.string.fw_smart_graphics_title),
        subtitle = stringResource(R.string.fw_recommended) + " · " + stringResource(R.string.fw_smart_graphics_summary),
        icon = FwIcons.Auto,
        card = true,
    ) {
        if (job != null && job.state != AddonJob.State.DONE) JobState(job)

        FwButton(stringResource(R.string.fw_install), { c.installRecommended() }, kind = FwButtonKind.Ghost, enabled = c.working == null && job?.active != true, small = true)
    }
}

@Composable
private fun JobState(job: AddonJob) = Text(jobLabel(job), style = Fw.Data.copy(color = if (job.state == AddonJob.State.FAILED) Fw.Warn else Fw.Link), maxLines = 1)

/** What a list says when it has nothing to show. */
@Composable
private fun EmptyNote(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 21.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(FwIcons.Addons, contentDescription = null, tint = Fw.Muted, modifier = Modifier.size(30.dp))

        Text(text, style = Fw.Secondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))

        action()
    }
}

@Composable
private fun AddonList(c: AddonsController, state: LazyListState, rowFocus: FocusRequester, wide: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val browse = c.mode == AddonsController.Mode.BROWSE
    val empty = when {
        c.loading -> stringResource(R.string.fw_searching)
        c.listings.isNotEmpty() -> null
        browse -> c.browseError ?: stringResource(R.string.fw_nothing_found_try_another_name)
        c.installed == null -> stringResource(R.string.fw_reading_your_addons_folder)
        // A search or a category can leave the list empty too.
        c.installed?.isNotEmpty() == true -> stringResource(R.string.fw_nothing_found_try_another_name)
        else -> stringResource(R.string.fw_no_addons_installed_yet_switch_to_browse)
    }
    if (empty != null) {
        Column(modifier) {
            if (c.recommendedMissing) Box(Modifier.padding(horizontal = 21.dp)) { RecommendedCard(c) }

            EmptyNote(empty)
        }
        return
    }
    val busy = c.working != null
    val selectedListing = c.selected
    val jobs = c.jobs
    // The list clips, so its own padding leaves room for the focus ring.
    LazyColumn(modifier, state, PaddingValues(start = 21.dp, top = 5.dp, end = if (wide) 17.dp else 21.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c.recommendedMissing) item(key = "recommended") { Box(Modifier.keepInnerFocus()) { RecommendedCard(c) } }

        items(c.listings, key = { "${it.remote.provider}:${it.remote.projectId}" }) { listing ->
            val selected = selectedListing == listing
            // The list has a scroll of its own, so each row keeps the focus for the way back from the rail.
            Box(Modifier.keepInnerFocus()) {
                AddonRow(
                    listing = listing,
                    browse = browse,
                    // Marks the addon the details are of, so only where they stand beside it.
                    selected = selected && wide,
                    job = jobs[c.keyOf(listing)],
                    busy = busy,
                    curseForgeEnabled = c.curseForgeEnabled,
                    onFocusSelect = { c.selected = listing },
                    onClick = {
                        c.selected = listing
                        onOpen()
                    },
                    onInstall = {
                        c.selected = listing
                        c.install(listing)
                    },
                    onUpdate = { c.update(listing) },
                    modifier = if (selected) Modifier.focusRequester(rowFocus) else Modifier,
                )
            }
        }
    }
}

/** One store row: logo, name, author and, in Browse, the summary and download count; Installed shows installed vs latest. */
@Composable
private fun AddonRow(
    listing: AddonListing,
    browse: Boolean,
    selected: Boolean,
    job: AddonJob?,
    busy: Boolean,
    curseForgeEnabled: Boolean,
    onFocusSelect: () -> Unit,
    onClick: () -> Unit,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (remote, _, installed) = listing
    val file = remote.latest[listing.bestFlavor] ?: remote.latest.values.firstOrNull()
    val installedVersion = installed?.version?.takeIf { it.isNotBlank() }
    val latestVersion = file?.version?.takeIf { it.isNotBlank() }
    val version = if (listing.updateAvailable && installedVersion != null && latestVersion != null) "$installedVersion → $latestVersion" else installedVersion ?: latestVersion
    val meta = listOfNotNull(
        remote.author.takeIf { it.isNotBlank() }?.let { stringResource(R.string.fw_by_1_s, it) },
        remote.downloads.takeIf { browse && it > 0 }?.let { stringResource(R.string.fw_addon_downloads, compactCount(it)) },
    ).joinToString(" · ")
    val small = Fw.Data.copy(fontSize = 11.5.sp, color = Fw.Muted)
    FwRow(selected, onClick, modifier.heightIn(min = 79.dp).onFocusChanged { if (it.hasFocus) onFocusSelect() }) {
        AddonIcon(listing, 42.dp, lit = selected)

        Column(Modifier.weight(1f)) {
            Text(remote.name, style = Fw.RowTitle.copy(fontSize = 14.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 2.dp))
            if (meta.isNotEmpty()) Text(meta, style = Fw.Data, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (browse && remote.summary.isNotBlank()) Text(remote.summary, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!browse && version != null) Text(version, style = if (listing.updateAvailable) small.copy(color = Fw.Link) else small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            installed?.takeIf { !it.bundled && !it.linked && curseForgeEnabled }?.suggestion?.let {
                Text(stringResource(R.string.fw_addon_suggestion, it.name, it.author), style = small.copy(color = Fw.Link), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        when {
            job != null && job.state != AddonJob.State.DONE -> Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                JobState(job)
                if (job.state == AddonJob.State.DOWNLOADING) FwProgress(job.fraction, Modifier.width(72.dp))
            }
            installed?.bundled == true -> Text(stringResource(R.string.fw_addon_built_in), style = small, maxLines = 1)
            listing.updateAvailable -> FwButton(stringResource(R.string.fw_update), onUpdate, enabled = !busy, small = true)
            installed?.linked == false -> Text(stringResource(R.string.fw_addon_not_linked), style = small, maxLines = 1)
            installed != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(FwIcons.Check, contentDescription = null, tint = Fw.Ok, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.fw_installed), style = small.copy(color = Fw.Ok, fontWeight = FontWeight(630)), maxLines = 1)
            }
            else -> FwButton(stringResource(R.string.fw_get), onInstall, kind = FwButtonKind.Ghost, enabled = !busy && file?.installable == true, small = true)
        }
    }
}

private var cachedCompactLocale: Locale? = null
private var cachedCompactFormat: CompactDecimalFormat? = null

/** "1.2M", "34K": the locale's short form, as store lists show download counts. */
private fun compactCount(value: Long): String {
    val locale = Locale.getDefault()
    val fmt = cachedCompactFormat?.takeIf { cachedCompactLocale == locale }
        ?: CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).also {
            cachedCompactLocale = locale
            cachedCompactFormat = it
        }
    return fmt.format(value)
}

@Composable
internal fun DetailPage(c: AddonsController, listing: AddonListing, onBack: () -> Unit) {
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { back.requestFocus() } }
    FwTopBar(stringResource(R.string.fw_addons), onBack, backFocus = back)

    Detail(c, listing, Modifier.fillMaxSize().padding(horizontal = 21.dp, vertical = 12.dp))
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun Detail(c: AddonsController, listing: AddonListing, modifier: Modifier) {
    val localSource = stringResource(R.string.fw_this_device)
    val remote = listing.remote
    val file = remote.latest[listing.bestFlavor] ?: remote.latest.values.firstOrNull()
    LaunchedEffect(c.keyOf(listing)) { c.loadDescription(listing) }
    val description = c.descriptions[c.keyOf(listing)]
    val job = c.jobFor(listing)
    val flavor = flavorLabel(listing.bestFlavor, c.version)
    val byAuthor = stringResource(R.string.fw_by_1_s, remote.author)
    val subtitle = if (remote.author.isBlank()) flavor else "$byAuthor · $flavor"
    BoxWithConstraints(modifier) {
        // Buttons that stay put would leave nothing to read above them, so on little height they scroll along.
        val short = maxHeight < 165.dp
        val scroll = rememberScrollState()
        Column(if (short) Modifier.verticalScroll(scroll) else Modifier) {
            Column(
                (if (short) Modifier else Modifier.weight(1f, fill = false)).readWithArrows(scroll).then(if (short) Modifier else Modifier.verticalScroll(scroll)).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    AddonIcon(listing, 47.dp, lit = true)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(remote.name, style = Fw.Title.copy(fontSize = 18.sp, lineHeight = 22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, style = Fw.Data, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                DetailNotes(c, listing, job, file)

                Text(
                    when {
                        description != null -> description
                        c.keyOf(listing) in c.descriptions -> remote.summary.ifBlank { stringResource(R.string.fw_no_description) }
                        else -> remote.summary.ifBlank { stringResource(R.string.fw_loading_description) }
                    },
                    style = Fw.Secondary.copy(lineHeight = 20.sp, color = Fw.Symbol),
                    maxLines = 40,
                    overflow = TextOverflow.Ellipsis,
                )
                AddonArt(remote)
                Facts(
                    listOfNotNull(
                        file?.takeIf { it.version != listing.installed?.version }?.let { stringResource(R.string.fw_latest) to it.version },
                        listing.installed?.version?.let { stringResource(R.string.fw_installed) to it },
                        stringResource(R.string.fw_source) to listing.sources.joinToString(", ", transform = { sourceName(it, localSource) }).ifBlank { stringResource(R.string.fw_this_device) },
                        file?.dependencies?.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.fw_also_installs) to stringResource(R.string.fw_required_libraries_count, it.size) },
                        listing.installed?.folders?.let { stringResource(R.string.fw_folders) to it.joinToString(", ") },
                    ),
                )
            }
            if (job != null && job.active) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FwProgress(if (job.state == AddonJob.State.QUEUED) 0f else if (job.state == AddonJob.State.UNPACKING) 1f else job.fraction)
                    Text(jobDetail(job), style = Fw.Data)
                }
            }
            DetailActions(c, listing, file?.installable == true, job?.active == true)
        }
    }
}

/** Text longer than its room takes the focus of a controller, and up and down scroll it to its end before they leave it. */
@Composable
private fun Modifier.readWithArrows(scroll: ScrollState): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 80.dp.toPx() }
    return onKeyEvent { event ->
        val by = when (event.key) {
            Key.DirectionDown -> if (scroll.canScrollForward) step else return@onKeyEvent false
            Key.DirectionUp -> if (scroll.canScrollBackward) -step else return@onKeyEvent false
            else -> return@onKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
        true
    }
        .fwFocus(interaction, Fw.ButtonShape, lift = false)
        .focusable(enabled = scroll.maxValue in 1 until Int.MAX_VALUE, interactionSource = interaction)
}

/** What the player should know first: why it failed, what isn't linked, what can't be downloaded here. */
@Composable
private fun DetailNotes(c: AddonsController, listing: AddonListing, job: AddonJob?, file: RemoteFile?) {
    val unlinked = listing.installed?.takeIf { !it.bundled && !it.linked && c.curseForgeEnabled }
    if (job?.state == AddonJob.State.FAILED) Text(stringResource(R.string.fw_addon_job_failed_because, job.error.orEmpty()), style = Fw.Secondary.copy(color = Fw.Warn))

    unlinked?.suggestion?.let { (_, name, author) -> Text(stringResource(R.string.fw_addon_suggestion, name, author), style = Fw.Secondary.copy(color = Fw.Link)) }

    if (unlinked != null) Text(stringResource(R.string.fw_addon_not_linked_explanation), style = Fw.Secondary)

    if (file?.installable == false) Text(stringResource(R.string.fw_the_author_doesn_t_allow_downloads_through), style = Fw.Secondary.copy(color = Fw.Warn))
}

/** What can be done with the addon and where it comes from, and Remove at the other end. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DetailActions(c: AddonsController, listing: AddonListing, installable: Boolean, working: Boolean) {
    val (_, _, installed) = listing
    val pages = listing.pages
    val removable = !working && installed != null && !installed.bundled
    if (working && pages.isEmpty()) return
    val context = LocalContext.current
    val localSource = stringResource(R.string.fw_this_device)
    val idle = c.working == null
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val linking = c.linking
            val suggestion = installed?.suggestion?.takeIf { c.curseForgeEnabled }
            when {
                working -> Unit
                linking != null && c.curseForgeEnabled && c.mode == AddonsController.Mode.BROWSE && ProviderIds.CURSEFORGE in listing.sourceIds ->
                    FwButton(stringResource(R.string.fw_link_addon_to_this, linking.remote.name), { c.linkTo(listing) }, enabled = idle, small = true)
                installed == null -> FwButton(stringResource(R.string.fw_install), { c.install(listing) }, enabled = idle && installable, icon = FwIcons.Download, small = true)
                installed.bundled -> FwButton(stringResource(R.string.fw_addon_built_in), {}, enabled = false, small = true)
                !installed.linked && suggestion != null -> {
                    FwButton(stringResource(R.string.fw_addon_accept), { c.acceptSuggestion(listing) }, enabled = idle, small = true)

                    FwButton(stringResource(R.string.fw_addon_other), { c.findOnCurseForge(listing) }, kind = FwButtonKind.Ghost, enabled = idle, small = true)

                    FwButton(stringResource(R.string.fw_addon_dismiss), { c.dismissSuggestion(listing) }, kind = FwButtonKind.Ghost, enabled = idle, small = true)
                }
                !installed.linked -> if (c.curseForgeEnabled) FwButton(stringResource(R.string.fw_find_on_curseforge), { c.findOnCurseForge(listing) }, enabled = idle, small = true)
                listing.updateAvailable -> {
                    val toForever = installed.flavor == AddonFlavor.FALLBACK && listing.bestFlavor == AddonFlavor.MAIN
                    FwButton(stringResource(if (toForever) R.string.fw_switch_to_forever_version else R.string.fw_update), { c.update(listing) }, enabled = idle, small = true)
                }
            }

            pages.entries.take(3).forEach { (provider, url) -> FwLink(stringResource(R.string.fw_open_on_1_s, sourceName(provider, localSource)), { Links.open(context, url) }, icon = FwIcons.External) }
        }

        if (removable) FwButton(stringResource(R.string.fw_remove), { c.remove(listing) }, kind = FwButtonKind.Danger, enabled = idle, icon = FwIcons.Delete, small = true)
    }
}

/** The addon's own screenshots; nothing when its source has none, so one stock image never stands in for every addon. */
@Composable
private fun AddonArt(remote: RemoteAddon) {
    val (banner) = remote.screenshots.ifEmpty { return }
    Box(Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(Fw.CardShape).background(Fw.Raised)) {
        ArtImage(banner, Modifier.fillMaxSize(), fitIfNarrowerThan = 640, keepOnDisk = false)
    }
    if (remote.screenshots.size > 1) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(remote.screenshots.drop(1).take(8)) { shot ->
                Box(Modifier.size(width = 168.dp, height = 96.dp).clip(Fw.Shape).background(Fw.Raised)) {
                    ArtImage(shot, Modifier.fillMaxSize(), fitIfNarrowerThan = 320, keepOnDisk = false)
                }
            }
        }
    }
}

/**
 * Floating card while installs and updates run: the batch summary, then one row per job.
 * Retry and Close show once nothing is still running, same as before. Rows scroll when a batch is long
 * so the card doesn't cover the list.
 */
@Composable
private fun JobStrip(c: AddonsController, modifier: Modifier = Modifier) {
    val jobs = c.jobs.values.toList()
    val running = jobs.count { it.active }
    val failed = jobs.filter { it.state == AddonJob.State.FAILED }
    val done = jobs.count { it.state == AddonJob.State.DONE }
    val updating = jobs.all { it.update }
    Column(
        modifier
            .shadow(8.dp, Fw.CardShape, clip = false)
            .background(Fw.Dialog, Fw.CardShape)
            .border(1.dp, Fw.DialogLine, Fw.CardShape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val text = if (running > 0) {
                val single = jobs.singleOrNull()
                when {
                    single != null -> stringResource(if (single.update) R.string.fw_addon_updating else R.string.fw_addon_installing, single.name) + " · " + jobLabel(single)
                    updating -> stringResource(R.string.fw_addon_jobs_updating, jobs.size - running, jobs.size)
                    else -> stringResource(R.string.fw_addon_jobs_installing, jobs.size - running, jobs.size)
                }
            } else {
                listOfNotNull(
                    done.takeIf { it > 0 }?.let { stringResource(if (updating) R.string.fw_addon_jobs_updated else R.string.fw_addon_jobs_installed, it) },
                    failed.takeIf { it.isNotEmpty() }?.let { f -> stringResource(R.string.fw_addon_jobs_failed, f.size, f.joinToString(", ") { it.name }) },
                ).joinToString(" · ")
            }
            Text(
                text,
                style = Fw.RowTitle.copy(fontSize = 13.sp, lineHeight = 18.sp, color = if (running == 0 && failed.isNotEmpty()) Fw.Warn else Fw.Bone),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (running == 0) {
                if (failed.isNotEmpty()) FwButton(stringResource(R.string.fw_retry), c::retryFailed, kind = FwButtonKind.Ghost, small = true)

                FwButton(stringResource(R.string.fw_close), c::closeJobs, kind = FwButtonKind.Quiet, small = true)
            }
        }
        // The line above already names a single job, and only here an addon from a link can say what went wrong.
        jobs.singleOrNull()?.let {
            if (it.state == AddonJob.State.FAILED && !it.error.isNullOrBlank()) Text(it.error, style = Fw.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            return@Column JobBar(it)
        }

        Column(
            Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            jobs.forEach { JobLine(it) }
        }
    }
}

@Composable
private fun JobLine(job: AddonJob) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(job.name, style = Fw.Data.copy(color = Fw.Bone), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        JobBar(job, Modifier.weight(1f))
        Text(
            jobLabel(job),
            style = Fw.Data.copy(color = if (job.state == AddonJob.State.FAILED) Fw.Danger else Fw.Ash),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** An [FwProgress] that also says in its colour how the job ended. */
@Composable
private fun JobBar(job: AddonJob, modifier: Modifier = Modifier) {
    val ended = when (job.state) {
        AddonJob.State.DONE -> Fw.Ok
        AddonJob.State.FAILED -> Fw.Danger
        else -> null
    }
    if (ended != null) return Box(modifier.fillMaxWidth().height(4.dp).background(ended, Fw.Pill))
    FwProgress(if (job.state == AddonJob.State.QUEUED) 0f else if (job.state == AddonJob.State.UNPACKING) 1f else job.fraction, modifier)
}

/** A job's state in a few characters, for the list: Queued, 62%, 3.1 MB, Unpacking, Failed. */
@Composable
private fun jobLabel(job: AddonJob): String = when (job.state) {
    AddonJob.State.QUEUED -> stringResource(R.string.fw_addon_job_queued)
    AddonJob.State.DOWNLOADING -> job.fraction?.let { stringResource(R.string.fw_addon_job_percent, (it * 100).toInt()) } ?: megabytes(job.bytes) + " MB"
    AddonJob.State.UNPACKING -> stringResource(R.string.fw_addon_job_unpacking)
    AddonJob.State.DONE -> stringResource(R.string.fw_installed)
    AddonJob.State.FAILED -> stringResource(R.string.fw_addon_job_failed)
}

/** A running job for the detail panel: "Downloading 3.1 of 7.4 MB". */
@Composable
private fun jobDetail(job: AddonJob): String = when (job.state) {
    AddonJob.State.DOWNLOADING -> job.total?.let { stringResource(R.string.fw_addon_job_downloading_of, megabytes(job.bytes), megabytes(it)) }
        ?: stringResource(R.string.fw_addon_job_downloading, megabytes(job.bytes))
    else -> jobLabel(job)
}

private fun megabytes(bytes: Long) = String.format(java.util.Locale.ROOT, "%.1f", bytes / 1_048_576.0)

/** The source's logo over a neutral addon mark, which stays when there is no logo or it can't load (offline). */
@Composable
private fun AddonIcon(listing: AddonListing, size: Dp, lit: Boolean) {
    val maxWidthPx = with(LocalDensity.current) { (size.roundToPx() * 2).coerceAtLeast(128) }
    Box(Modifier.size(size).clip(Fw.CardShape).background(if (lit) Fw.SelectedLine.copy(alpha = 0.35f) else Fw.Stone2), contentAlignment = Alignment.Center) {
        Icon(FwIcons.Addons, contentDescription = null, tint = if (lit) Fw.Sky else Fw.Ash, modifier = Modifier.size(size * 0.55f))
        ArtImage(listing.remote.iconUrl, Modifier.fillMaxSize(), keepOnDisk = false, maxWidthPx = maxWidthPx)
    }
}

@Composable
private fun Facts(rows: List<Pair<String, String>>) {
    val line = @Composable { HorizontalDivider(color = Fw.Rule) }
    Column {
        line()

        Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { (label, value) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(label, style = Fw.Data.copy(fontSize = 12.5.sp))
                    Text(value, style = Fw.Data.copy(fontSize = 12.5.sp, color = Fw.Bone, fontWeight = FontWeight(630), textAlign = TextAlign.End), modifier = Modifier.weight(1f))
                }
            }
        }

        line()
    }
}

@Composable
fun flavorLabel(flavor: AddonFlavor, version: GameVersion = GameVersion.FOREVER) = when {
    version == GameVersion.FOREVER -> when (flavor) {
        AddonFlavor.MAIN -> stringResource(R.string.fw_addon_for_forever)
        AddonFlavor.FALLBACK -> stringResource(R.string.fw_addon_for_classic)
        AddonFlavor.OTHER -> stringResource(R.string.fw_addon_version_unknown_forever)
    }
    flavor == AddonFlavor.OTHER -> stringResource(R.string.fw_addon_version_unknown, version.displayName)
    else -> stringResource(R.string.fw_addon_for_version, version.displayName)
}

@Composable
private fun categoryLabel(category: AddonCategory): String = stringResource(when (category) {
    AddonCategory.QUESTS -> R.string.fw_category_quests
    AddonCategory.MAP -> R.string.fw_category_map
    AddonCategory.RAIDS -> R.string.fw_category_raids
    AddonCategory.COMBAT -> R.string.fw_category_combat
    AddonCategory.UNIT_FRAMES -> R.string.fw_category_unit_frames
    AddonCategory.ACTION_BARS -> R.string.fw_category_action_bars
    AddonCategory.BUFFS -> R.string.fw_category_buffs
    AddonCategory.BAGS -> R.string.fw_category_bags
    AddonCategory.AUCTION -> R.string.fw_category_auction
    AddonCategory.PROFESSIONS -> R.string.fw_category_professions
    AddonCategory.CHAT -> R.string.fw_category_chat
    AddonCategory.TOOLTIPS -> R.string.fw_category_tooltips
    AddonCategory.INTERFACE -> R.string.fw_category_interface
    AddonCategory.CLASS -> R.string.fw_category_class
    AddonCategory.PVP -> R.string.fw_category_pvp
    AddonCategory.PETS -> R.string.fw_category_pets
    AddonCategory.LIBRARIES -> R.string.fw_category_libraries
    AddonCategory.OTHER -> R.string.fw_category_other
})

private fun sourceName(id: String, localSource: String) = when (id) {
    "curseforge" -> "CurseForge"
    "github" -> "GitHub"
    "local" -> localSource
    else -> id
}

internal fun addonsControllerFor(root: String, product: app.gamenative.wow.product.WowProduct?, scope: kotlinx.coroutines.CoroutineScope, context: android.content.Context): AddonsController? =
    product?.let { AddonsController(File(root), it, scope, context) }
