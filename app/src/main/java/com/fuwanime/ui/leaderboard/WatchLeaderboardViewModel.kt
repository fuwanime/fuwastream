package com.fuwanime.ui.leaderboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.leaderboard.LeaderboardSettings
import com.fuwanime.data.leaderboard.WatchBoard
import com.fuwanime.data.leaderboard.WatchLeaderboardEntry
import com.fuwanime.data.leaderboard.WatchStanding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Community watch leaderboards: total watch time and longest streak.
 *
 * Both boards read the same endpoint with a different `board` value, so switching tabs refetches
 * instead of holding two payloads — the numbers change as other people sync, and a stale cached
 * board would be worse than a short spinner.
 */
class WatchLeaderboardViewModel(private val api: AccountApiClient) : ViewModel() {

    data class UiState(
        val board: WatchBoard = WatchBoard.Time,
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val entries: List<WatchLeaderboardEntry> = emptyList(),
        val standing: WatchStanding? = null,
        val failed: Boolean = false,
        /** Null until the settings call answers; the toggle stays hidden rather than guessing. */
        val optOut: Boolean? = null,
        val optOutBusy: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var ticket = 0

    init {
        load(WatchBoard.Time)
        loadSettings()
    }

    fun selectBoard(board: WatchBoard) {
        if (board == _state.value.board) return
        load(board)
    }

    fun retry() = load(_state.value.board)

    /**
     * Pull-to-refresh: recompute the caller's totals first (their own synced days may have moved),
     * then re-read the board so their rank reflects the new numbers.
     */
    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            api.refreshWatchLeaderboard()
            load(_state.value.board, refresh = true)
        }
    }

    fun setOptOut(optOut: Boolean) {
        if (_state.value.optOutBusy) return
        viewModelScope.launch {
            _state.update { it.copy(optOutBusy = true) }
            when (val res = api.setLeaderboardOptOut(optOut)) {
                is AccountResult.Ok -> {
                    _state.update { it.copy(optOut = res.data.optOut, optOutBusy = false) }
                    // Hiding yourself changes the list, so re-read it.
                    load(_state.value.board)
                }
                is AccountResult.Error -> _state.update { it.copy(optOutBusy = false) }
            }
        }
    }

    private fun load(board: WatchBoard, refresh: Boolean = false) {
        val mine = ++ticket
        _state.update { s ->
            val same = s.board == board
            s.copy(
                board = board,
                loading = !same || (!refresh && s.entries.isEmpty()),
                refreshing = same && refresh,
                failed = false,
                entries = if (same) s.entries else emptyList(),
                standing = if (same) s.standing else null,
            )
        }
        viewModelScope.launch {
            when (val res = api.watchLeaderboard(board)) {
                is AccountResult.Ok -> {
                    if (mine != ticket) return@launch
                    _state.update {
                        it.copy(loading = false, refreshing = false, entries = res.data.entries, standing = res.data.standing, failed = false)
                    }
                }
                is AccountResult.Error -> {
                    if (mine != ticket) return@launch
                    _state.update { it.copy(loading = false, refreshing = false, failed = true) }
                }
            }
        }
    }

    private fun loadSettings() {
        viewModelScope.launch {
            when (val res = api.leaderboardSettings()) {
                is AccountResult.Ok -> _state.update { it.copy(optOut = res.data.optOut) }
                // Signed out or offline: keep the toggle hidden, the board still works.
                is AccountResult.Error -> _state.update { it.copy(optOut = null) }
            }
        }
    }
}

/** Message-free helper so the screen does not import LeaderboardSettings. */
internal fun LeaderboardSettings.isHidden(): Boolean = optOut
