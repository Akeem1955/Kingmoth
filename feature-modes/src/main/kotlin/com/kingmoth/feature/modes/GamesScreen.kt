package com.kingmoth.feature.modes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** The Games_Section. It lists only the game modes that are built. */
@Composable
fun GamesScreen(onPractice: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Games", style = MaterialTheme.typography.headlineSmall)
        Card(onClick = onPractice, modifier = Modifier.fillMaxWidth().testTag("games_practice")) {
            Column(Modifier.padding(16.dp)) {
                Text("Practice vs computer", style = MaterialTheme.typography.titleMedium)
                Text("Fight a computer Fighter with your own workout stats. Nothing is recorded.")
            }
        }
    }
}
