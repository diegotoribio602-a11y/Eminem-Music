/**
 * M Music v1.10 (#23): radio por estado de ánimo.
 *
 * Ocho ánimos en botones grandes. Al tocar uno, la radio se arma y
 * empieza a sonar (la canción semilla sale de la biblioteca o de
 * YouTube, según lo que haya), y la pantalla vuelve a la principal
 * para que se vea el reproductor.
 */
package com.diego.mmc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.diego.mmc.LocalPlayerConnection
import com.diego.mmc.LocalPlayerAwareWindowInsets
import com.diego.mmc.R
import androidx.compose.material3.TopAppBar
import com.diego.mmc.ui.utils.backToMain
import com.diego.mmc.viewmodels.Mood
import com.diego.mmc.viewmodels.MoodRadioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodRadioScreen(
    navController: NavController,
    viewModel: MoodRadioViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val moods = Mood.entries

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.mood_radio)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back),
                    )
                }
            },
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            items(moods) { mood ->
                Button(
                    onClick = {
                        viewModel.startMoodRadio(mood) { queue ->
                            playerConnection.playQueue(queue)
                            navController.backToMain()
                        }
                    },
                    enabled = loading == null,
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                ) {
                    if (loading == mood) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    Text(viewModel.moodName(mood))
                }
            }
            item {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        if (error != null) {
            Text(
                text = error!!,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
