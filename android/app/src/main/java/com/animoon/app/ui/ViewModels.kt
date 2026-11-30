package com.animoon.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.animoon.app.R
import com.animoon.app.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel : ViewModel() {
    private val _state = MutableStateFlow<UiState<HomeResponse>>(UiState.Loading)
    val state: StateFlow<UiState<HomeResponse>> = _state.asStateFlow()
    private val _news = MutableStateFlow<List<NewsItem>>(emptyList())
    val news: StateFlow<List<NewsItem>> = _news.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            _news.value = try { Net.api.news() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        }
        // personalised "recommended" row appears/disappears with login
        viewModelScope.launch { Session.token.drop(1).collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            _state.value = UiState.Loading
            _state.value = try {
                UiState.Success(Net.api.home())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState.Error(e.message ?: "error")
            }
        }
    }
}

data class LibraryState(
    val query: String = "",
    val genre: String? = null,
    val status: String? = null,
    val sort: String = "new",
    val minRating: Double? = null,
    val year: Int? = null,
    val items: List<AnimeCard> = emptyList(),
    val page: Int = 0,
    val loading: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
) {
    val activeFilters: Int
        get() = listOf(status != null, sort != "new", minRating != null, year != null).count { it }
}

class LibraryViewModel : ViewModel() {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private val _genres = MutableStateFlow<List<Genre>>(emptyList())
    val genres: StateFlow<List<Genre>> = _genres.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            _genres.value = try { Net.api.genres() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        }
        reload(0)
    }

    fun setQuery(q: String) { _state.update { it.copy(query = q) }; reload(350) }
    fun setGenre(g: String?) { _state.update { it.copy(genre = g) }; reload(0) }
    fun setStatus(s: String?) { _state.update { it.copy(status = s) }; reload(0) }
    fun setSort(s: String) { _state.update { it.copy(sort = s) }; reload(0) }
    fun setMinRating(r: Double?) { _state.update { it.copy(minRating = r) }; reload(0) }
    fun setYear(y: Int?) { _state.update { it.copy(year = y) }; reload(0) }
    fun clearFilters() { _state.update { it.copy(status = null, sort = "new", minRating = null, year = null) }; reload(0) }
    fun retry() = reload(0)

    private fun reload(delayMs: Long) {
        job?.cancel()
        job = viewModelScope.launch {
            delay(delayMs)
            _state.update { it.copy(items = emptyList(), page = 0, endReached = false, error = null) }
            fetch()
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.endReached || s.error != null || job?.isActive == true) return
        job = viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        val s = _state.value
        _state.update { it.copy(loading = true, error = null) }
        try {
            val r = Net.api.search(
                q = s.query.trim().ifEmpty { null }, genre = s.genre, year = s.year,
                status = s.status, minRating = s.minRating, sort = s.sort, page = s.page + 1,
            )
            _state.update { it.copy(items = it.items + r.items, page = s.page + 1, endReached = r.items.size < 24) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(error = e.message ?: "error") }
        } finally {
            _state.update { it.copy(loading = false) }
        }
    }
}

class DetailViewModel(private val id: Int) : ViewModel() {
    private val _state = MutableStateFlow<UiState<AnimeDetail>>(UiState.Loading)
    val state: StateFlow<UiState<AnimeDetail>> = _state.asStateFlow()
    private val _user = MutableStateFlow(UserState())
    val user: StateFlow<UserState> = _user.asStateFlow()
    private val _comments = MutableStateFlow<List<CommentItem>>(emptyList())
    val comments: StateFlow<List<CommentItem>> = _comments.asStateFlow()
    private val _posting = MutableStateFlow(false)
    val posting: StateFlow<Boolean> = _posting.asStateFlow()
    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    init {
        load()
        viewModelScope.launch { Session.token.drop(1).collect { fetch(silent = true) } }
    }

    fun load() { viewModelScope.launch { _state.value = UiState.Loading; fetch(silent = false) } }

    private suspend fun fetch(silent: Boolean) {
        try {
            val d = Net.api.detail(id)
            _user.value = d.user ?: UserState()
            _state.value = UiState.Success(d)
            _comments.value = try {
                Net.api.comments(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _comments.value
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!silent) _state.value = UiState.Error(e.message ?: "error")
        }
    }

    private fun toggle(get: (UserState) -> Boolean, set: (UserState, Boolean) -> UserState, call: suspend (Boolean) -> Unit) {
        val old = _user.value
        val on = !get(old)
        _user.value = set(old, on)
        viewModelScope.launch {
            try {
                call(on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _user.value = old
                _events.tryEmit(R.string.action_failed)
            }
        }
    }

    fun toggleFavorite() = toggle({ it.favorite }, { s, v -> s.copy(favorite = v) }) { on ->
        if (on) Net.api.addFavorite(id) else Net.api.removeFavorite(id)
    }

    fun toggleWatchlist() = toggle({ it.watchlist }, { s, v -> s.copy(watchlist = v) }) { on ->
        if (on) Net.api.addWatchlist(id) else Net.api.removeWatchlist(id)
    }

    fun rate(score: Int) {
        val old = _user.value
        _user.value = old.copy(score = score)
        viewModelScope.launch {
            try {
                Net.api.rate(id, ScoreBody(score))
                fetch(silent = true) // pick up the new average
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _user.value = old
                _events.tryEmit(R.string.action_failed)
            }
        }
    }

    fun postComment(text: String) {
        val body = text.trim()
        if (body.isEmpty() || _posting.value) return
        viewModelScope.launch {
            _posting.value = true
            try {
                Net.api.postComment(CommentBody(id, body))
                _comments.value = Net.api.comments(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(R.string.action_failed)
            } finally {
                _posting.value = false
            }
        }
    }

    fun report(commentId: Int) {
        viewModelScope.launch {
            try {
                Net.api.report(ReportBody(commentId, "inappropriate"))
                _events.tryEmit(R.string.report_sent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(R.string.action_failed)
            }
        }
    }
}

data class AuthState(val loading: Boolean = false, val error: Int? = null)

class AuthViewModel : ViewModel() {
    private val _state = MutableStateFlow(AuthState())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    fun submit(register: Boolean, email: String, username: String, password: String) {
        viewModelScope.launch {
            _state.value = AuthState(loading = true)
            try {
                val r = if (register) Net.api.register(RegisterBody(email.trim(), username.trim(), password))
                else Net.api.login(LoginBody(email.trim(), password))
                Session.save(r.token, r.user)
                Sync.pushAsync(Session.context)
                Sync.pullAsync(Session.context)
                _state.value = AuthState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: retrofit2.HttpException) {
                _state.value = AuthState(error = when (e.code()) {
                    401 -> R.string.auth_error_credentials
                    409 -> R.string.auth_error_exists
                    400 -> R.string.auth_error_input
                    429 -> R.string.auth_error_rate
                    else -> R.string.error_loading
                })
            } catch (e: Exception) {
                _state.value = AuthState(error = R.string.error_loading)
            }
        }
    }
}

data class ProfileState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val stats: StatsResponse? = null,
    val favorites: List<AnimeCard> = emptyList(),
    val watchlist: List<AnimeCard> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val continueWatching: List<HistoryItem> = emptyList(),
    val friends: List<FriendItem> = emptyList(),
    val friendActivity: List<FriendActivity> = emptyList(),
)

class ProfileViewModel : ViewModel() {
    private val _events = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val events: SharedFlow<Int> = _events.asSharedFlow()

    fun addFriend(username: String) = friendAction(R.string.friend_request_sent) { Net.api.addFriend(username.trim()) }
    fun acceptFriend(username: String) = friendAction(R.string.friend_accepted) { Net.api.acceptFriend(username) }

    private fun friendAction(ok: Int, call: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                call()
                _events.tryEmit(ok)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: retrofit2.HttpException) {
                _events.tryEmit(if (e.code() == 404) R.string.friend_not_found else R.string.action_failed)
            } catch (e: Exception) {
                _events.tryEmit(R.string.action_failed)
            }
        }
    }

    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = false) }
            try {
                coroutineScope {
                    val stats = async { Net.api.stats() }
                    val fav = async { Net.api.favorites() }
                    val wl = async { Net.api.watchlist() }
                    val hist = async { Net.api.history() }
                    val cont = async { Net.api.continueWatching() }
                    val fr = async { try { Net.api.friends() } catch (e: Exception) { emptyList() } }
                    val fa = async { try { Net.api.friendsActivity() } catch (e: Exception) { emptyList() } }
                    _state.value = ProfileState(
                        loading = false, stats = stats.await(), favorites = fav.await(),
                        watchlist = wl.await(), history = hist.await(), continueWatching = cont.await(),
                        friends = fr.await(), friendActivity = fa.await(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = true) }
            }
        }
    }
}

class PlayerViewModel(private val id: Int) : ViewModel() {
    // a downloaded copy (if any) is offered first and also works with no connection
    private fun withLocal(p: PlayResponse): PlayResponse {
        val off = Downloads.offlinePlay(Session.context, id) ?: return p
        return p.copy(sources = off.sources + p.sources)
    }

    private val _state = MutableStateFlow<UiState<PlayResponse>>(UiState.Loading)
    val state: StateFlow<UiState<PlayResponse>> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = UiState.Loading
            _state.value = try {
                UiState.Success(withLocal(Net.api.play(id)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Downloads.offlinePlay(Session.context, id)?.let { UiState.Success(it) } ?: UiState.Error(e.message ?: "error")
            }
        }
    }
}
