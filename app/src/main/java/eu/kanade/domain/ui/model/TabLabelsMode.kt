package eu.kanade.domain.ui.model

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class TabLabelsMode(val titleRes: StringResource) {
    ALWAYS(MR.strings.lock_always),
    SELECTED(MR.strings.tab_labels_selected),
    NEVER(MR.strings.lock_never),
}
