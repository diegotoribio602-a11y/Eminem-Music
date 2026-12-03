/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.diego.mmc.ui.screens.search

import android.content.Context
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import com.diego.mmc.LocalNavController
import com.diego.mmc.innertube.models.WatchEndpoint
import com.diego.mmc.innertube.utils.YouTubeUrlParser
import com.diego.mmc.LocalDatabase
import com.diego.mmc.LocalIsPlayerExpanded
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.R
import com.diego.mmc.constants.PauseSearchHistoryKey
import com.diego.mmc.constants.SearchSource
import com.diego.mmc.constants.SearchSourceKey
import com.diego.mmc.db.entities.SearchHistory
import com.diego.mmc.playback.queues.YouTubeQueue
import com.diego.mmc.ui.component.HideOnScrollFAB
import com.diego.mmc.utils.SearchRoutes
import com.diego.mmc.utils.rememberEnumPreference
import com.diego.mmc.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    pureBlack: Boolean,
    savedStateHandle: SavedStateHandle,
) {
    val navController = LocalNavController.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val isPlayerExpanded = LocalIsPlayerExpanded.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lazyListState = rememberLazyListState()
    var isHandlingScrollToTop by remember { mutableStateOf(false) }
    var isSearchFieldFocused by remember { mutableStateOf(false) }

    // Show the keyboard for the search field, escalating the request.
    // What v1.2 and v1.3 both tried — Compose's keyboardController.show()
    // and InputMethodManager.showSoftInput(SHOW_IMPLICIT) — never opened
    // the keyboard on Diego's phone. SHOW_IMPLICIT means "the user did not
    // explicitly request the keyboard", and the system may refuse it when
    // focus was gained through accessibility (a screen reader's double-tap
    // is not a touch gesture, so the request looks non-user-initiated).
    // The last step therefore uses SHOW_FORCED, which is an explicit user
    // request and is honoured. Every attempt logs its result
    // (showSoftInput returns false when the IME refuses) together with
    // isActive/isAcceptingText, so a future failure can be diagnosed
    // from logcat instead of guessing.
    fun showKeyboard() {
        val focusOk =
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                Log.w("SearchScreen", "requestFocus failed", e)
                false
            }
        view.requestFocus()
        keyboardController?.show()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        view.postDelayed({
            val shown = imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT) == true
            Log.d(
                "SearchScreen",
                "showKeyboard implicit: shown=$shown active=${imm?.isActive(view)} " +
                    "accepting=${imm?.isAcceptingText} focusOk=$focusOk focused=$isSearchFieldFocused",
            )
        }, 150)
        // Escalation: if the IME still is not accepting text, the implicit
        // request was refused — force it as an explicit user request.
        view.postDelayed({
            if (imm?.isAcceptingText != true) {
                val shown = imm?.showSoftInput(view, InputMethodManager.SHOW_FORCED) == true
                Log.d(
                    "SearchScreen",
                    "showKeyboard forced: shown=$shown active=${imm?.isActive(view)} " +
                        "accepting=${imm?.isAcceptingText}",
                )
            }
        }, 400)
    }

    // Explicit "open keyboard" fallback, wired to the visible button next
    // to the field. If even the forced request fails, tell the user with a
    // message instead of failing silently, so the failure is reported.
    fun openKeyboardExplicit() {
        showKeyboard()
        view.postDelayed({
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (imm?.isAcceptingText != true) {
                Log.w(
                    "SearchScreen",
                    "Keyboard could not be opened: active=${imm?.isActive(view)} " +
                        "accepting=${imm?.isAcceptingText}",
                )
                Toast.makeText(
                    context,
                    context.getString(R.string.keyboard_could_not_open),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }, 800)
    }

    // Interaction source for the search field: a real touch press on the
    // field does not always give it input focus, so on every press,
    // explicitly request focus and show the keyboard instead of relying
    // on the default tap-to-focus behaviour. NOTE: a screen reader's
    // double-tap performs an accessibility click, which does NOT emit a
    // PressInteraction — so this handler never fires for a screen-reader
    // user. The reliable paths for them are the onFocusChanged handler
    // below (focus gained through the accessibility click) and the
    // explicit "Abrir teclado" button.
    val searchFieldInteractionSource = remember { MutableInteractionSource() }
    LaunchedEffect(searchFieldInteractionSource) {
        searchFieldInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                focusRequester.requestFocus()
                showKeyboard()
            }
        }
    }

    val scrollToTopCount by savedStateHandle.getStateFlow("scrollToTopCount", 0).collectAsStateWithLifecycle(initialValue = 0)

    var lastHandledCount by rememberSaveable { mutableIntStateOf(0) }
    // Request focus (and the keyboard) when entering Search, retrying until
    // the field actually has focus. The old code tried once, 100 ms after
    // entry: the navigation transition may still be running and, with a
    // screen reader active, focus timing is unpredictable, so that one-shot
    // request silently missed (requestFocus() fails without throwing, and the
    // empty catch hid nothing) and the keyboard never opened.
    LaunchedEffect(Unit) {
        if (isPlayerExpanded) return@LaunchedEffect
        repeat(10) {
            kotlinx.coroutines.delay(120)
            focusRequester.requestFocus()
            if (isSearchFieldFocused) {
                // Focus landed (onFocusChanged also shows the keyboard,
                // but call it explicitly too in case that handler missed).
                showKeyboard()
                return@LaunchedEffect
            }
        }
        Log.w("SearchScreen", "Search field never gained focus after 10 attempts")
    }
    LaunchedEffect(scrollToTopCount) {
        if (scrollToTopCount > lastHandledCount) {
            lastHandledCount = scrollToTopCount
            isHandlingScrollToTop = true

            kotlinx.coroutines.delay(100)

            if (!isPlayerExpanded) {
                focusManager.clearFocus(force = true)
                kotlinx.coroutines.delay(50)
                // The onFocusChanged handler below shows the keyboard once
                // focus lands on the field; no separate show() call needed.
                focusRequester.requestFocus()
            }

            kotlinx.coroutines.delay(500)
            isHandlingScrollToTop = false
        }
    }

    var searchSource by rememberEnumPreference(SearchSourceKey, SearchSource.ONLINE)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)

    fun handleSearch(searchQuery: String) {
        if (searchQuery.isEmpty()) {
            return
        }

        focusManager.clearFocus()

        when (val parsedUrl = YouTubeUrlParser.parse(searchQuery)) {
            is YouTubeUrlParser.ParsedUrl.Video -> {
                playerConnection?.playQueue(
                    YouTubeQueue(
                        WatchEndpoint(videoId = parsedUrl.id),
                    ),
                )
            }

            is YouTubeUrlParser.ParsedUrl.Playlist -> {
                navController.navigate("online_playlist/${parsedUrl.id}")
            }

            is YouTubeUrlParser.ParsedUrl.Album -> {
                navController.navigate("album/MPREb_${parsedUrl.id}")
            }

            is YouTubeUrlParser.ParsedUrl.Artist -> {
                navController.navigate("artist/${parsedUrl.id}")
            }

            null -> {
                navController.navigate(SearchRoutes.resultRoute(searchQuery))
            }
        }

        if (!pauseSearchHistory) {
            coroutineScope.launch(Dispatchers.IO) {
                database.query {
                    insert(SearchHistory(query = searchQuery))
                }
            }
        }
    }

    val onSearch: (String) -> Unit = { searchQuery -> handleSearch(searchQuery) }

    val onSearchFromSuggestion: (String) -> Unit = { searchQuery -> handleSearch(searchQuery) }

    // Hint text for the search field, computed here (in @Composable scope)
    // because stringResource() cannot be called inside a Modifier lambda.
    // Used as the placeholder and as the field's screen-reader label.
    val searchHint =
        stringResource(
            when (searchSource) {
                SearchSource.LOCAL -> R.string.search_library
                SearchSource.ONLINE -> R.string.search_yt_music
            },
        )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.search)) },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.dismiss),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
                    ),
            )
        },
        containerColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .padding(top = paddingValues.calculateTopPadding())
                    .fillMaxSize(),
        ) {
            // Search controls live in the main content, not in the
            // TopAppBar: the TopAppBar title row is cramped and can fall
            // outside a screen reader's swipe traversal, so the field
            // and the "Abrir teclado" button were invisible to Diego
            // in v1.4 even though the code was there. Here they are in
            // the normal content flow, first in traversal order.
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Material3 TextField, not a bare BasicTextField: it
                // brings the full IME integration (focus, input
                // connection, keyboard handling). Its placeholder is
                // the accessible name — a forced contentDescription
                // on an editable field can mask the typed text from
                // the screen reader, so none is set here.
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    interactionSource = searchFieldInteractionSource,
                    modifier =
                        Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            // Show the keyboard whenever the field gains focus,
                            // however focus got there: the auto-request on entry
                            // or the user tapping the field (including a
                            // screen reader's double-tap, which performs a
                            // click on the field). Without this, a missed
                            // one-shot focus request meant the keyboard never
                            // opened at all.
                            .onFocusChanged { focusState ->
                                isSearchFieldFocused = focusState.isFocused
                                if (focusState.isFocused) {
                                    showKeyboard()
                                }
                            },
                    textStyle =
                        TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                        ),
                    placeholder = { Text(text = searchHint) },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            imeAction = ImeAction.Search,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onSearch = { onSearch(query.text) },
                        ),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.primary,
                        ),
                )
                if (query.text.isNotEmpty()) {
                    IconButton(onClick = { query = TextFieldValue("") }) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = stringResource(R.string.clear_search),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        searchSource =
                            if (searchSource == SearchSource.ONLINE) {
                                SearchSource.LOCAL
                            } else {
                                SearchSource.ONLINE
                            }
                    },
                ) {
                    Icon(
                        painter =
                            painterResource(
                                when (searchSource) {
                                    SearchSource.LOCAL -> R.drawable.library_music
                                    SearchSource.ONLINE -> R.drawable.language
                                },
                            ),
                        contentDescription =
                            stringResource(
                                when (searchSource) {
                                    // Tapping switches to the other source.
                                    SearchSource.LOCAL -> R.string.search_yt_music
                                    SearchSource.ONLINE -> R.string.search_library
                                },
                            ),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Big, easy-to-find "Abrir teclado" button: forces the
            // keyboard open as an explicit user request (SHOW_FORCED)
            // and reports it if even that fails, instead of failing
            // silently.
            Button(
                onClick = { openKeyboardExplicit() },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .height(56.dp),
            ) {
                Text(
                    text = stringResource(R.string.open_keyboard),
                    fontSize = 18.sp,
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                when (searchSource) {
                    SearchSource.LOCAL -> {
                        LocalSearchScreen(
                            query = query.text,
                            onDismiss = { navController.navigateUp() },
                            pureBlack = pureBlack,
                        )
                    }

                    SearchSource.ONLINE -> {
                        OnlineSearchScreen(
                            query = query.text,
                            onQueryChange = { query = it },
                            onSearch = onSearchFromSuggestion,
                            onDismiss = { /* Don't dismiss when searching from suggestions */ },
                            pureBlack = pureBlack,
                        )
                    }
                }

                HideOnScrollFAB(
                    lazyListState = lazyListState,
                    icon = R.drawable.mic,
                    onClick = { navController.navigate("recognition") },
                )
            }
        }
    }

    // Handle lifecycle events to manage keyboard visibility
    DisposableEffect(lifecycleOwner, isPlayerExpanded) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        if (isHandlingScrollToTop) return@LifecycleEventObserver
                        // Always hide keyboard when resuming if player is expanded
                        if (isPlayerExpanded) {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                    }

                    Lifecycle.Event.ON_PAUSE -> {
                        if (isHandlingScrollToTop) return@LifecycleEventObserver
                        // Clear focus when pausing to prevent keyboard from showing on resume
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }

                    else -> {}
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)

        // Initial check - hide keyboard if player is expanded
        if (isPlayerExpanded) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}