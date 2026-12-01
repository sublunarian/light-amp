package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen

/** How a [ConfirmScreen] was left. */
enum class ConfirmAnswer { CONFIRM, CANCEL, BACK }

/**
 * [question] on a page of its own before something goes for good, with [detail],
 * what else comes of it, small underneath: CONFIRM in the middle of the bar and X,
 * for no, at its left. See [confirm].
 */
class ConfirmScreen(
    sealed: SealedLightActivity,
    private val question: String,
    private val detail: String?,
) : AmpScreen<ConfirmAnswer>(sealed) {

    @Composable
    override fun Content() {
        PlayerTheme {
            Column(modifier = Modifier.fillMaxSize()) {
                AppHeader(onBack = { goBack(ConfirmAnswer.BACK) })
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = px(INSET_PX)),
                    verticalArrangement = Arrangement.spacedBy(px(DETAIL_GAP_PX), Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppText(
                        question,
                        pxSp(LightType.COPY_PX),
                        role = TextRole.Copy,
                        align = TextAlign.Center,
                        balanced = true,
                    )
                    if (detail != null) {
                        AppText(
                            detail,
                            pxSp(LightType.DETAIL_PX),
                            role = TextRole.Detail,
                            align = TextAlign.Center,
                            balanced = true,
                        )
                    }
                }
                ActionBar(
                    start = {
                        BarButton({ goBack(ConfirmAnswer.CANCEL) }) {
                            AppIcon(AppIcons.Close, size = px(SDK_GLYPH_PX))
                        }
                    },
                    centre = {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .appClickable { goBack(ConfirmAnswer.CONFIRM) }
                                .padding(horizontal = px(CONFIRM_PAD_PX)),
                            contentAlignment = Alignment.Center,
                        ) {
                            // As the stock Notes tool's SAVE.
                            AppText(
                                "CONFIRM",
                                pxSp(LightType.COPY_PX),
                                role = TextRole.Button,
                                weight = FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    },
                )
            }
        }
    }
}

/**
 * Ask [question] on a page of its own. X comes back here, as backing out with a
 * swipe does. The header's back goes one step further, off this page unless
 * [onBack] says otherwise, once the question has gone.
 */
fun SimpleLightScreen<*>.confirm(
    question: String,
    detail: String? = null,
    onBack: () -> Unit = { goBack() },
    onConfirm: () -> Unit,
) {
    navigateTo<ConfirmAnswer>(
        { ConfirmScreen(it, question, detail) },
        resultCallback = { answer ->
            when (answer) {
                ConfirmAnswer.CONFIRM -> onConfirm()
                ConfirmAnswer.BACK -> onBack()
                ConfirmAnswer.CANCEL -> Unit
            }
        },
    )
}

private const val INSET_PX = 80

/** As between Song Info's lines and its details. */
private const val DETAIL_GAP_PX = 84

/** Room to tap either side of the word, short of the X's square. */
private const val CONFIRM_PAD_PX = 40
