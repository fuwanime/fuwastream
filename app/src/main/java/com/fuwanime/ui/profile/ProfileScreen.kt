package com.fuwanime.ui.profile
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.ui.components.FuwaLinearProgress

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.ui.account.AccountManageCard
import com.fuwanime.ui.community.OwnPicksSection
import com.fuwanime.data.ProfileRepository
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.ProfileUi
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.donate.LeaderboardApi
import com.fuwanime.data.donate.SupporterCheck
import com.fuwanime.util.fuwaViewModel
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.stats.watchTimeLabel
import com.fuwanime.ui.stats.weekdayLabel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(private val repo: ProfileRepository, private val leaderboard: LeaderboardApi) : ViewModel() {
    val ui: StateFlow<ProfileUi?> = repo.observe().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val levelUps: Flow<Int> = repo.levelUps

    fun rename(name: String) = viewModelScope.launch { repo.setName(name) }

    fun equip(borderId: String?, onResult: (Boolean) -> Unit) = viewModelScope.launch { onResult(repo.setEquippedBorder(borderId)) }

    /** Asks the server whether [name] has tipped on Trakteer; a match unlocks and equips the Supporter border. */
    fun claimSupporter(name: String, onResult: (AccountResult<SupporterCheck>) -> Unit) = viewModelScope.launch {
        val result = leaderboard.checkSupporter(name)
        if (result is AccountResult.Ok && result.data.eligible) {
            repo.unlockSupporterBorder()
            repo.setEquippedBorder(ProfileRules.BORDER_SUPPORTER)
        }
        onResult(result)
    }
}

@StringRes
internal fun titleRes(level: Int): Int = when (level) {
    1 -> R.string.profile_title_1
    2 -> R.string.profile_title_2
    3 -> R.string.profile_title_3
    4 -> R.string.profile_title_4
    5 -> R.string.profile_title_5
    6 -> R.string.profile_title_6
    7 -> R.string.profile_title_7
    8 -> R.string.profile_title_8
    9 -> R.string.profile_title_9
    else -> R.string.profile_title_10
}

@StringRes
internal fun borderRes(id: String): Int = when (id) {
    ProfileRules.BORDER_SAKURA -> R.string.profile_border_sakura
    ProfileRules.BORDER_OCEAN -> R.string.profile_border_ocean
    ProfileRules.BORDER_SUPPORTER -> R.string.profile_border_supporter
    else -> R.string.profile_border_gold
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileRoute(
    onBack: () -> Unit,
    onOpenPicks: () -> Unit = {},
    onOpenPicksList: (String) -> Unit = {},
    onEditPicksList: (String) -> Unit = {},
    /** Opens the full statistics screen; the card on this page only shows a summary. */
    onStats: () -> Unit = {},
    /** Opens the community viewer boards; null hides the row (signed out). */
    onLeaderboard: (() -> Unit)? = null,
) {
    val vm: ProfileViewModel = fuwaViewModel { c, _ -> ProfileViewModel(c.profileRepository, c.leaderboardApi) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val settingsStore = remember(context) { (context.applicationContext as com.fuwanime.FuwaApp).container.settingsStore }
    val container = remember(context) { (context.applicationContext as com.fuwanime.FuwaApp).container }
    val accountAuth by container.accountAuthStore.state.collectAsStateWithLifecycle()
    val res = context.resources
    // The profile shown belongs to the signed-in account, or to this phone's guest profile when signed out.
    val modeText = accountAuth?.user?.username?.let { res.getString(R.string.profile_mode_account, it) }
        ?: res.getString(R.string.profile_mode_guest)
    val say: (String) -> Unit = { msg -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = copyPickedProfileImage(context, uri, "avatar")
                if (path != null) {
                    settingsStore.setCustomAvatarPath(path)
                    // Signed-in accounts also publish the picture so comments can show it.
                    if (container.accountAuthStore.current() != null) {
                        val upload = encodeAvatarUpload(path)
                        val up = if (upload != null) {
                            container.accountApiClient.uploadAvatar(upload.mime, upload.base64)
                        } else {
                            AccountResult.Error(400, "encode_failed")
                        }
                        when (up) {
                            is AccountResult.Ok -> say(context.getString(R.string.profile_avatar_uploaded))
                            is AccountResult.Error -> say(context.getString(R.string.profile_avatar_upload_failed))
                        }
                    }
                }
            }
        }
    }
    val pickBorder = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = copyPickedProfileImage(context, uri, "border")
                if (path != null) {
                    settingsStore.setCustomBorderPath(path)
                    vm.equip(ProfileRepository.CUSTOM_BORDER_ID) {}
                }
            }
        }
    }
    // Level-ups from watching time while the screen is open.
    LaunchedEffect(vm) { vm.levelUps.collect { say(res.getString(R.string.profile_level_up, it)) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val p = ui ?: return@Scaffold
        var editing by remember { mutableStateOf(false) }
        var showSupporterDialog by remember { mutableStateOf(false) }
        var supporterName by remember { mutableStateOf("") }
        var supporterBusy by remember { mutableStateOf(false) }
        val displayName = p.name.ifBlank { stringResource(R.string.profile_default_name) }
        LazyColumn(
            Modifier.readableWidth(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = 32.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(
                    p = p,
                    displayName = displayName,
                    modeText = modeText,
                    onEdit = { editing = true },
                    onPickAvatar = { pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onResetAvatar = {
                        scope.launch {
                            deleteProfileImage(p.customAvatarPath)
                            settingsStore.setCustomAvatarPath(null)
                            if (container.accountAuthStore.current() != null) {
                                val removed = container.accountApiClient.deleteAvatar()
                                if (removed is AccountResult.Error) say(context.getString(R.string.profile_avatar_remove_failed))
                            }
                        }
                    },
                )
            }
            item { AccountManageCard() }
            item(key = "picks") {
                OwnPicksSection(
                    api = container.accountApiClient,
                    authStore = container.accountAuthStore,
                    onOpenList = onOpenPicksList,
                    onEditList = onEditPicksList,
                    onOpenAll = onOpenPicks,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { Text(stringResource(R.string.profile_levels_header), style = MaterialTheme.typography.titleMedium) }
            item(key = "levelPath") { LevelPathCard(p) }
            item { Text(stringResource(R.string.mine_stats_title), style = MaterialTheme.typography.titleMedium) }
            item(key = "stats") { StatsCard(p, onStats) }
            if (onLeaderboard != null) {
                item(key = "leaderboard") { LeaderboardEntryCard(onLeaderboard) }
            }
            item { Text(stringResource(R.string.profile_borders_header), style = MaterialTheme.typography.titleMedium) }
            if (ProfileRules.BORDER_SUPPORTER !in p.unlockedBorders) {
                item(key = "supporterClaim") {
                    OutlinedButton(
                        onClick = {
                            supporterName = p.name.ifBlank { accountAuth?.user?.username.orEmpty() }
                            showSupporterDialog = true
                        },
                    ) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.profile_supporter_claim))
                    }
                }
            }
            item {
                val isCustomEquipped = p.equippedBorder == ProfileRepository.CUSTOM_BORDER_ID && !p.customBorderPath.isNullOrBlank()
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = p.equippedBorder == null,
                        onClick = { vm.equip(null) {} },
                        label = { Text(stringResource(R.string.profile_border_none)) },
                    )
                    if (!p.customBorderPath.isNullOrBlank()) {
                        FilterChip(
                            selected = isCustomEquipped,
                            onClick = { vm.equip(ProfileRepository.CUSTOM_BORDER_ID) {} },
                            label = { Text(stringResource(R.string.profile_border_custom)) },
                            leadingIcon = {
                                AvatarWithBorder(
                                    border = null,
                                    size = 24.dp,
                                    reduceMotion = true,
                                    avatarPath = p.customAvatarPath,
                                    customBorderPath = p.customBorderPath,
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    stringResource(R.string.profile_border_clear_custom),
                                    Modifier.size(16.dp).clickable {
                                        scope.launch {
                                            if (isCustomEquipped) vm.equip(null) {}
                                            deleteProfileImage(p.customBorderPath)
                                            settingsStore.setCustomBorderPath(null)
                                        }
                                    },
                                )
                            },
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = { pickBorder.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        label = { Text(stringResource(R.string.profile_border_pick_image)) },
                        leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(16.dp)) },
                    )
                    ProfileRules.borders.forEach { b ->
                        val unlocked = b.id in p.unlockedBorders
                        FilterChip(
                            selected = p.equippedBorder == b.id,
                            onClick = {
                                vm.equip(b.id) { ok -> if (!ok) say(res.getString(R.string.profile_error_equip)) }
                            },
                            enabled = unlocked,
                            label = { Text(stringResource(borderRes(b.id))) },
                            leadingIcon = {
                                if (unlocked) AvatarWithBorder(b, 24.dp, reduceMotion = true, avatarPath = p.customAvatarPath)
                                else Icon(Icons.Rounded.Lock, stringResource(R.string.profile_border_locked), Modifier.size(14.dp))
                            },
                        )
                    }
                }
            }
        }
        if (editing) NameDialog(p.name, onDismiss = { editing = false }) { vm.rename(it); editing = false }
        if (showSupporterDialog) {
            SupporterDialog(
                initial = supporterName,
                busy = supporterBusy,
                onDismiss = { if (!supporterBusy) showSupporterDialog = false },
                onClaim = { input ->
                    supporterBusy = true
                    vm.claimSupporter(input) { result ->
                        supporterBusy = false
                        when {
                            result is AccountResult.Ok && result.data.eligible -> {
                                showSupporterDialog = false
                                say(res.getString(R.string.profile_supporter_claimed))
                            }
                            result is AccountResult.Ok -> say(res.getString(R.string.profile_supporter_not_found))
                            else -> say(res.getString(R.string.profile_supporter_error))
                        }
                    }
                },
            )
        }
    }
}

/** Level ladder replacing the old quests: titles, border rewards and how far away each level is. */
@Composable
private fun LevelPathCard(p: ProfileUi) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            p.nextLevelXp?.let { next ->
                Text(
                    stringResource(R.string.profile_level_next, (next - p.xp).coerceAtLeast(0).toInt(), p.level + 1),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ProfileRules.levels.indices.drop(1).forEach { idx ->
                val level = idx + 1
                val def = ProfileRules.levels[idx]
                val reached = p.level >= level
                val levelColor = Color(def.color)
                val reward = ProfileRules.borderAtLevel(level)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (reached) levelColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            level.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (reached) levelColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(titleRes(level)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (reward != null) {
                        val border = ProfileRules.border(reward)
                        if (border != null && reached) {
                            AvatarWithBorder(border, 22.dp, reduceMotion = true, avatarPath = p.customAvatarPath)
                        } else {
                            Icon(
                                Icons.Rounded.Lock,
                                stringResource(R.string.profile_border_locked),
                                Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            stringResource(borderRes(reward)),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (reached) {
                        Icon(
                            Icons.Rounded.Check,
                            stringResource(R.string.profile_level_reached),
                            Modifier.size(18.dp),
                            tint = levelColor,
                        )
                    }
                }
            }
        }
    }
}

/** Watch statistics filling the space the quest cards used to take: totals, today's XP, streak, last seven days. */
@Composable
private fun StatsCard(p: ProfileUi, onStats: () -> Unit) {
    val res = LocalContext.current.resources
    val s = p.stats
    val todayActive = s.todayWatchedMs >= ProfileRules.STREAK_DAY_MIN_MS
    // The card is a doorway to the full stats screen, so the whole surface is the tap target.
    Card(onClick = onStats, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell(stringResource(R.string.mine_stats_total), watchTimeLabel(res, s.watchedMs), Modifier.weight(1f))
                StatCell(
                    stringResource(R.string.profile_stats_xp_today),
                    stringResource(R.string.profile_xp_gain, ProfileRules.xpForWatch(s.todayWatchedMs).toInt()),
                    Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell(stringResource(R.string.mine_stats_episodes_done), s.episodesWatched.toString(), Modifier.weight(1f))
                StatCell(stringResource(R.string.profile_stats_chapters), s.chaptersRead.toString(), Modifier.weight(1f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.profile_stats_streak),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.profile_streak_days, s.streak),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (!todayActive) {
                    Text(
                        stringResource(if (s.streak > 0) R.string.profile_streak_keep else R.string.profile_streak_start),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(R.string.mine_stats_last7),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WeekBars(s.weekMs, s.today)
        }
    }
}

/** Doorway to the community viewer boards; a full row because it is a destination, not a stat. */
@Composable
private fun LeaderboardEntryCard(onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.EmojiEvents,
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.leaderboard_watch_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.leaderboard_watch_entry_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Seven small bars, one per local day, scaled to the tallest day in the window. */
@Composable
private fun WeekBars(weekMs: List<Long>, today: Int) {
    val locale = LocalConfiguration.current.locales[0]
    val max = (weekMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Row(
        Modifier.fillMaxWidth().height(68.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        weekMs.forEachIndexed { i, ms ->
            val day = today - weekMs.size + 1 + i
            val fraction = (ms.toFloat() / max).coerceIn(0f, 1f)
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .width(14.dp)
                            .fillMaxHeight(if (ms > 0) fraction.coerceAtLeast(0.08f) else 0.04f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (ms > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    weekdayLabel(day, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Header(
    p: ProfileUi,
    displayName: String,
    modeText: String,
    onEdit: () -> Unit,
    onPickAvatar: () -> Unit,
    onResetAvatar: () -> Unit,
) {
    val levelColor = Color(ProfileRules.levels[p.level - 1].color)
    val isCustomBorder = p.equippedBorder == ProfileRepository.CUSTOM_BORDER_ID && !p.customBorderPath.isNullOrBlank()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AvatarWithBorder(
            border = if (isCustomBorder) null else p.equippedBorder?.let { ProfileRules.border(it) },
            size = 112.dp,
            reduceMotion = LocalReduceMotion.current,
            avatarPath = p.customAvatarPath,
            customBorderPath = if (isCustomBorder) p.customBorderPath else null,
            modifier = Modifier.clip(CircleShape).clickable(onClick = onPickAvatar),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onPickAvatar) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.profile_avatar_change))
            }
            if (!p.customAvatarPath.isNullOrBlank()) {
                TextButton(onClick = onResetAvatar) {
                    Text(stringResource(R.string.profile_avatar_reset))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(displayName, style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, stringResource(R.string.profile_edit_name)) }
        }
        Text(
            stringResource(R.string.profile_level_title, p.level, stringResource(titleRes(p.level))),
            color = levelColor,
            style = MaterialTheme.typography.titleMedium,
        )
        val next = p.nextLevelXp
        if (next == null) {
            Text(stringResource(R.string.profile_xp_max, p.xp.toInt()), style = MaterialTheme.typography.bodyMedium)
        } else {
            FuwaLinearProgress(
                progress = { ((p.xp - p.levelStartXp).toFloat() / (next - p.levelStartXp)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = levelColor,
            )
            Text(stringResource(R.string.profile_xp, p.xp.toInt(), next.toInt()), style = MaterialTheme.typography.bodyMedium)
        }
        Text(modeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_edit_name)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(ProfileRepository.MAX_NAME) },
                label = { Text(stringResource(R.string.profile_name_label)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.profile_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mine_cancel)) } },
    )
}

/** Asks for the name shown on Trakteer so [ProfileViewModel.claimSupporter] can verify it with the server. */
@Composable
private fun SupporterDialog(initial: String, busy: Boolean, onDismiss: () -> Unit, onClaim: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_supporter_dialog_title)) },
        text = {
            Column {
                Text(stringResource(R.string.profile_supporter_dialog_desc), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.size(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(80) },
                    label = { Text(stringResource(R.string.profile_supporter_name_hint)) },
                    singleLine = true,
                    enabled = !busy,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onClaim(text) }, enabled = !busy && text.isNotBlank()) { Text(stringResource(R.string.profile_claim)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.mine_cancel)) } },
    )
}
