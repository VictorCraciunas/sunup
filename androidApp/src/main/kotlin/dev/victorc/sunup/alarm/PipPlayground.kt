package dev.victorc.sunup.alarm

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.pip.AnimatedPip
import dev.victorc.sunup.core.designsystem.components.pip.PipReaction
import dev.victorc.sunup.core.designsystem.components.pip.rememberPipState
import dev.victorc.sunup.core.designsystem.theme.SunupTheme

/**
 * The new, animated Pip (Compose port of design/rive/pip) on its own, to compare with the
 * Rive preview: pick a mood, fire a reaction, tap him. Temporary, like the rest of the bench.
 */
@Composable
fun PipPlayground() {
    var mood by remember { mutableStateOf(PipMood.SLEEPY) }
    val pip = rememberPipState(initialMood = PipMood.SLEEPY)

    Column(verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm)) {
        Text("PIP PLAYGROUND (NEW PIP)", style = SunupTheme.typography.label, color = SunupTheme.colors.inkMuted)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Jumps, sparkles, confetti and Zs draw above Pip's box: leave them room.
                .padding(top = SunupTheme.spacing.xxl * 2, bottom = SunupTheme.spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedPip(mood = mood, state = pip, size = 220.dp, contentDescription = "Pip, the new design")
        }

        Text("Mood (sleepy to anything plays the wake-up)", style = SunupTheme.typography.bodySmall, color = SunupTheme.colors.inkMuted)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            PipMood.entries.forEach { m ->
                TextButton(onClick = { mood = m }) {
                    Text(if (m == mood) "• ${m.label()}" else m.label())
                }
            }
        }

        Text("Reactions (tapping Pip is a poke)", style = SunupTheme.typography.bodySmall, color = SunupTheme.colors.inkMuted)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            PipReaction.entries.forEach { r ->
                TextButton(onClick = { pip.react(r) }) { Text(r.label()) }
            }
        }
        Text(
            "Compare with the Rive version: rive design/rive/pip (data mood=..., data correct=1).",
            style = SunupTheme.typography.bodySmall,
            color = SunupTheme.colors.inkMuted,
        )
    }
}

private fun PipMood.label(): String = when (this) {
    PipMood.SLEEPY -> "Sleepy"
    PipMood.AWAKE -> "Awake"
    PipMood.HAPPY -> "Happy"
}

private fun PipReaction.label(): String = when (this) {
    PipReaction.CORRECT -> "Correct"
    PipReaction.WRONG -> "Wrong"
    PipReaction.CELEBRATE -> "Celebrate"
    PipReaction.POKE -> "Poke"
}
