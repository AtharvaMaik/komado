package eu.kanade.presentation.more.settings.widget

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import eu.kanade.domain.ui.model.ThemeMode
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SegmentedControl
import tachiyomi.presentation.core.i18n.stringResource

private val options = listOf(
    ThemeMode.SYSTEM to MR.strings.theme_system,
    ThemeMode.LIGHT to MR.strings.theme_light,
    ThemeMode.DARK to MR.strings.theme_dark,
)

@Composable
internal fun AppThemeModePreferenceWidget(
    value: ThemeMode,
    onItemClick: (ThemeMode) -> Unit,
) {
    BasePreferenceWidget(
        subcomponent = {
            SegmentedControl(
                selectedIndex = options.indexOfFirst { it.first == value },
                segmentCount = options.size,
                onSegmentClick = { onItemClick(options[it].first) },
            ) { index, _ ->
                Text(
                    text = stringResource(options[index].second),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}
