package org.stypox.dicio.cards

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.Headline

/** Graphical/speech output for a direct card or trigger action, with optional confirmation. */
class CardActionOutput(
    private val message: String,
    private val confirmLabel: String? = null,
    private val onConfirm: (() -> Unit)? = null,
) : SkillOutput {
    override fun getSpeechOutput(ctx: SkillContext): String = message

    @Composable
    override fun GraphicalOutput(ctx: SkillContext) {
        Headline(text = message)
        if (confirmLabel != null && onConfirm != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                ) {
                    Text(confirmLabel)
                }
                OutlinedButton(
                    onClick = {},
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                ) {
                    Text(stringResource(R.string.cards_cancel))
                }
            }
        }
    }
}
