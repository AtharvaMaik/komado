package eu.kanade.presentation.reader.book

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.reader.epub.BookReaderActions
import eu.kanade.tachiyomi.ui.reader.epub.HandsFree
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.ReadAloudState
import eu.kanade.tachiyomi.ui.reader.epub.readaloud.SleepOption
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Person
import mihon.icons.materialsymbols.rounded.Remove
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.SkipNext
import mihon.icons.materialsymbols.rounded.SkipPrevious
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.text.DecimalFormat

/** What the read aloud pill has opened above its buttons. */
internal enum class PillChoice { SPEED, VOICE, SLEEP }

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f)

private fun formatSpeed(speed: Float): String = DecimalFormat("0.##").format(speed)

/** The controls of reading aloud, in place of the bottom bar. A choice opens above them, in the same surface. */
@Composable
internal fun ReadAloudPill(
    state: ReadAloudState,
    actions: BookReaderActions,
    modifier: Modifier = Modifier,
    initialChoice: PillChoice? = null,
) {
    var choice by rememberSaveable { mutableStateOf(initialChoice) }
    fun toggle(wanted: PillChoice) {
        choice = wanted.takeUnless { it == choice }
    }

    FloatingSurface(modifier = modifier, shape = RoundedCornerShape(28.dp)) {
        Column(
            modifier = Modifier.padding(4.dp).width(336.dp).animateContentSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (choice) {
                PillChoice.SPEED -> SpeedChoices(state.speed) {
                    actions.setReadAloudSpeed(it)
                    choice = null
                }
                PillChoice.VOICE -> VoiceChoices(state) {
                    actions.setVoice(it)
                    choice = null
                }
                PillChoice.SLEEP -> SleepChoices(state.sleep) {
                    actions.setSleepTimer(it)
                    choice = null
                }
                null -> Unit
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarButton(
                    MaterialSymbols.Rounded.SkipPrevious,
                    MR.strings.book_previous_sentence,
                    onClick = actions::previousSentence,
                )
                BarButton(
                    icon = if (state.playing) {
                        MaterialSymbols.RoundedFilled.Pause
                    } else {
                        MaterialSymbols.RoundedFilled.PlayArrow
                    },
                    label = if (state.playing) MR.strings.action_pause else MR.strings.action_resume,
                    onClick = actions::toggleReadAloud,
                )
                BarButton(
                    MaterialSymbols.Rounded.SkipNext,
                    MR.strings.book_next_sentence,
                    onClick = actions::nextSentence,
                )
                TextChoiceButton(
                    text = stringResource(MR.strings.book_speed_times, formatSpeed(state.speed)),
                    description = stringResource(MR.strings.book_speed),
                    onClick = { toggle(PillChoice.SPEED) },
                )
                BarButton(
                    MaterialSymbols.Rounded.Person,
                    MR.strings.book_voice,
                    // With one voice or none there's nothing to choose
                    enabled = state.voices.size > 1,
                ) { toggle(PillChoice.VOICE) }
                val minutesLeft = state.sleepMinutesLeft
                if (minutesLeft != null) {
                    TextChoiceButton(
                        text = stringResource(MR.strings.book_sleep_minutes, minutesLeft),
                        description = stringResource(MR.strings.book_sleep_timer),
                        highlighted = true,
                        onClick = { toggle(PillChoice.SLEEP) },
                    )
                } else {
                    BarButton(
                        MaterialSymbols.Rounded.Schedule,
                        MR.strings.book_sleep_timer,
                        modifier = if (state.sleep == SleepOption.Off) {
                            Modifier
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        },
                    ) { toggle(PillChoice.SLEEP) }
                }
                BarButton(MaterialSymbols.Rounded.Close, MR.strings.action_close, onClick = actions::stopReadAloud)
            }
        }
    }
}

/** The controls of scrolling or turning pages by itself. */
@Composable
internal fun HandsFreePill(handsFree: HandsFree, actions: BookReaderActions, modifier: Modifier = Modifier) {
    FloatingSurface(modifier = modifier) {
        Row(modifier = Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(
                MaterialSymbols.Rounded.Remove,
                MR.strings.book_slower,
                enabled = handsFree.speed > HandsFree.SPEEDS.first,
            ) { actions.changeHandsFreeSpeed(faster = false) }
            Text(
                text = stringResource(MR.strings.book_speed_level, handsFree.speed),
                style = MaterialTheme.typography.labelLarge.tabular,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 72.dp),
            )
            BarButton(
                MaterialSymbols.Rounded.Add,
                MR.strings.book_faster,
                enabled = handsFree.speed < HandsFree.SPEEDS.last,
            ) { actions.changeHandsFreeSpeed(faster = true) }
            BarButton(
                icon = if (handsFree.running) {
                    MaterialSymbols.RoundedFilled.Pause
                } else {
                    MaterialSymbols.RoundedFilled.PlayArrow
                },
                label = if (handsFree.running) MR.strings.action_pause else MR.strings.action_resume,
                onClick = actions::toggleHandsFree,
            )
            BarButton(MaterialSymbols.Rounded.Close, MR.strings.action_close, onClick = actions::stopHandsFree)
        }
    }
}

@Composable
private fun TextChoiceButton(
    text: String,
    description: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    val background = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(if (highlighted) Modifier.background(background) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium.tabular, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedChoices(selected: Float, onSelect: (Float) -> Unit) {
    ChoiceGroup(stringResource(MR.strings.book_speed)) {
        SPEEDS.forEach { speed ->
            ChoiceChip(
                text = stringResource(MR.strings.book_speed_times, formatSpeed(speed)),
                selected = speed == selected,
                onClick = { onSelect(speed) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepChoices(selected: SleepOption, onSelect: (SleepOption) -> Unit) {
    ChoiceGroup(stringResource(MR.strings.book_sleep_timer)) {
        SleepOption.CHOICES.forEach { option ->
            ChoiceChip(
                text = when (option) {
                    SleepOption.Off -> stringResource(MR.strings.off)
                    is SleepOption.After -> stringResource(MR.strings.book_sleep_minutes, option.minutes)
                    SleepOption.EndOfChapter -> stringResource(MR.strings.book_sleep_end_of_chapter)
                },
                selected = option == selected,
                onClick = { onSelect(option) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceGroup(title: String, choices: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PanelLabel(title)
        FlowRow(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices()
        }
    }
}

@Composable
private fun VoiceChoices(state: ReadAloudState, onSelect: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PanelLabel(stringResource(MR.strings.book_voice))
        LazyColumn(modifier = Modifier.heightIn(max = 240.dp).padding(bottom = 4.dp)) {
            items(state.voices, key = { it.name }) { voice ->
                val selected = voice.name == state.voice
                Text(
                    text = voice.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (selected) {
                                Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                            } else {
                                Modifier
                            },
                        )
                        .selectable(selected = selected, role = Role.RadioButton) { onSelect(voice.name) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
        }
    }
}
