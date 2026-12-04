@file:Suppress("LongMethod", "TooManyFunctions")

package es.sebas1705.offlinegame.ui.components

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import es.sebas1705.common.utlis.UiModePreviews
import es.sebas1705.core.resources.R
import es.sebas1705.models.Categories
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordModel
import es.sebas1705.offlinegame.viewmodel.OfflineGameState
import es.sebas1705.offlinegame.viewmodel.RevealCardData
import es.sebas1705.offlinegame.viewmodel.RevealFace
import es.sebas1705.offlinegame.viewmodel.cardOf
import es.sebas1705.ui.components.PrimaryActionButton
import es.sebas1705.ui.components.SectionHeader
import es.sebas1705.ui.components.StatusChip
import es.sebas1705.ui.components.StatusChipVariant
import es.sebas1705.ui.theme.AppDimens
import es.sebas1705.ui.theme.AppTheme
import es.sebas1705.ui.theme.cardShape
import kotlin.math.roundToInt

private const val REVEAL_THRESHOLD_DP = 60
private const val REVEAL_MAX_LIFT_DP = 96
private const val REVEAL_CARD_MIN_HEIGHT_DP = 260
private const val COMPACT_CARD_HEIGHT_DP = 260
private const val ARROW_BOB_DP = 10f
private const val ARROW_BOB_MS = 700

@Composable
internal fun RevealProgressDots(currentRevealIndex: Int, totalPlayers: Int) {
    Row(
        // The header already announces "player X of N", so the dots are decorative.
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(AppDimens.spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalPlayers) { index ->
            val isDone = index < currentRevealIndex
            val isCurrent = index == currentRevealIndex
            val dotColor by animateColorAsState(
                targetValue = when {
                    isDone || isCurrent -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                },
                label = "dot_color_$index"
            )
            val dotSize by animateDpAsState(
                targetValue = if (isCurrent) 14.dp else 9.dp,
                animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
                label = "dot_size_$index"
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .background(color = dotColor, shape = CircleShape)
                    .border(
                        width = if (isCurrent) 2.dp else 1.dp,
                        color = if (isCurrent || isDone) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
            )
        }
    }
}

@Composable
internal fun RevealGameInfoBar(
    totalPlayers: Int,
    impostorCount: Int,
    showImpostorCount: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.spacing.sm, Alignment.CenterHorizontally)
    ) {
        StatusChip(
            text = stringResource(R.string.core_resources_info_players, totalPlayers),
            icon = Icons.Outlined.People
        )
        if (showImpostorCount) {
            StatusChip(
                text = stringResource(R.string.core_resources_info_impostors, impostorCount),
                variant = StatusChipVariant.Warning,
                icon = Icons.Outlined.TheaterComedy
            )
        }
    }
}

@Composable
internal fun RevealHeader(
    playerIndex: Int,
    playersSize: Int,
    currentPlayerName: String,
    sharedWordGame: Boolean = false
) {
    SectionHeader(
        title = stringResource(
            R.string.core_resources_player_progress,
            playerIndex + 1,
            playersSize,
            currentPlayerName
        ),
        subtitle = stringResource(
            if (sharedWordGame) R.string.core_resources_swipe_card_word
            else R.string.core_resources_swipe_card_reveal
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
@Suppress("LongParameterList")
internal fun RevealCard(
    uiState: OfflineGameState,
    card: RevealCardData,
    rotationY: Float,
    fillHeight: Boolean = false,
    onRevealDone: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val revealThreshold = with(density) { REVEAL_THRESHOLD_DP.dp.toPx() }
    val maxLift = with(density) { REVEAL_MAX_LIFT_DP.dp.toPx() }
    // The card only lifts while the finger drags it; once released it rests in its slot, so the
    // revealed face is never pushed under the top bar.
    var dragOffset by remember(uiState.currentRevealIndex) { mutableFloatStateOf(0f) }
    val lift by animateFloatAsState(
        targetValue = dragOffset,
        animationSpec = if (dragOffset == 0f) spring() else snap(),
        label = "reveal_card_lift"
    )
    val reveal = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onRevealDone()
    }
    val cardColor by animateColorAsState(
        targetValue = when {
            !uiState.revealedCurrentCard -> MaterialTheme.colorScheme.primaryContainer
            else -> card.face.containerColor()
        },
        animationSpec = if (uiState.revealedCurrentCard) tween(durationMillis = 400) else snap(),
        label = "card_container_color"
    )
    Box(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .offset { IntOffset(0, lift.roundToInt()) }
                .graphicsLayer {
                    this.rotationY = rotationY
                    cameraDistance = 16f * density.density
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    // Once revealed, vertical gestures belong to the scrollable face.
                    enabled = !uiState.revealedCurrentCard,
                    state = rememberDraggableState { delta ->
                        dragOffset = (dragOffset + delta).coerceIn(-maxLift, 0f)
                    },
                    onDragStopped = {
                        if (dragOffset <= -revealThreshold) reveal()
                        dragOffset = 0f
                    }
                ),
            onClick = {
                if (!uiState.revealedCurrentCard) reveal()
            },
            shape = MaterialTheme.cardShape,
            colors = CardDefaults.cardColors(containerColor = cardColor),
            elevation = CardDefaults.cardElevation(defaultElevation = AppDimens.elevation.high)
        ) {
            RevealCardBody(
                playerIndex = uiState.currentRevealIndex,
                scrollable = uiState.revealedCurrentCard,
                fillHeight = fillHeight
            ) { compact ->
                RevealCardContent(
                    uiState = uiState,
                    card = card,
                    rotationY = rotationY,
                    compact = compact
                )
            }
        }
    }
}

/**
 * Centers the face inside the card. On a card that is short for the current font scale (a phone in
 * landscape with large text) the face is laid out compactly, and scrolls if it still does not fit.
 */
@Composable
private fun RevealCardBody(
    playerIndex: Int,
    scrollable: Boolean,
    fillHeight: Boolean,
    content: @Composable (compact: Boolean) -> Unit
) {
    // Keyed so that a player never inherits the previous player's scroll position.
    val scrollState = key(playerIndex) { rememberScrollState() }
    val heightModifier = if (fillHeight) Modifier.fillMaxHeight() else Modifier
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().then(heightModifier)) {
        val compact = maxHeight < (COMPACT_CARD_HEIGHT_DP * LocalDensity.current.fontScale).dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (fillHeight) Modifier.fillMaxHeight()
                    else Modifier.heightIn(min = REVEAL_CARD_MIN_HEIGHT_DP.dp)
                )
                .verticalScroll(scrollState, enabled = scrollable),
            contentAlignment = Alignment.Center
        ) {
            content(compact)
        }
        // Sits in a corner, inside the horizontal padding of the face, so it never covers the text.
        if (scrollable && scrollState.canScrollForward) {
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(AppDimens.spacing.xs)
                    .background(color = MaterialTheme.colorScheme.surface, shape = CircleShape)
            )
        }
    }
}

@Composable
private fun RevealCardContent(
    uiState: OfflineGameState,
    card: RevealCardData,
    rotationY: Float,
    compact: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (rotationY > 90f) this.rotationY = 180f
            }
            .padding(
                horizontal = AppDimens.spacing.xl,
                vertical = if (compact) AppDimens.spacing.sm else AppDimens.spacing.xl
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (uiState.revealedCurrentCard) {
            RevealedRoleFace(uiState = uiState, card = card, compact = compact)
        } else {
            HiddenCardFace(playerName = uiState.currentPlayerName)
        }
    }
}

/** Front of the card: the player's name and the swipe hint. */
@Composable
private fun HiddenCardFace(playerName: String) {
    val bob by rememberInfiniteTransition(label = "reveal_arrow").animateFloat(
        initialValue = 0f,
        targetValue = -ARROW_BOB_DP,
        animationSpec = infiniteRepeatable(tween(ARROW_BOB_MS), RepeatMode.Reverse),
        label = "reveal_arrow_bob"
    )
    Icon(
        imageVector = Icons.Outlined.KeyboardArrowUp,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .size(48.dp)
            .offset(y = bob.dp)
    )
    Text(
        text = playerName,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(AppDimens.spacing.md))
    Text(
        text = stringResource(R.string.core_resources_swipe_up_reveal),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        textAlign = TextAlign.Center
    )
}

/** Back of the card: what the player is shown to be and what they are allowed to know. */
@Composable
private fun RevealedRoleFace(
    uiState: OfflineGameState,
    card: RevealCardData,
    compact: Boolean
) {
    val spacing = AppDimens.spacing
    val face = card.face
    val onFace = face.onFaceColor()
    // The icon is decorative, so it is the first thing to go when height is scarce.
    if (!compact) {
        Icon(
            imageVector = face.icon(),
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = onFace
        )
        Spacer(Modifier.height(spacing.sm))
    }
    Text(
        text = stringResource(face.titleRes()),
        style = MaterialTheme.typography.headlineSmall,
        color = onFace,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(spacing.md))
    Text(
        text = when (face) {
            RevealFace.Blank -> stringResource(R.string.core_resources_role_blank_hint)
            RevealFace.Impostor -> stringResource(R.string.core_resources_clue_prefix, card.secret)
            // The title already says it is their word.
            RevealFace.SharedWord -> card.secret
            RevealFace.Civilian, RevealFace.Jester, RevealFace.Detective ->
                stringResource(R.string.core_resources_word_prefix, card.secret)
        },
        // The Blank Impostor gets a whole sentence here instead of a word or a clue.
        style = if (compact && face == RevealFace.Blank) MaterialTheme.typography.bodyLarge
        else MaterialTheme.typography.titleLarge,
        color = onFace,
        textAlign = TextAlign.Center
    )
    RoleExtraLine(uiState = uiState, face = face, color = onFace)
}

/** The note under the word: the Jester's goal, the Detective's pair or the impostors' teammates. */
@Composable
private fun RoleExtraLine(uiState: OfflineGameState, face: RevealFace, color: Color) {
    val text = when (face) {
        RevealFace.Jester -> stringResource(R.string.core_resources_role_jester_hint)
        RevealFace.Detective -> uiState.detectiveNames()?.let { (a, b) ->
            stringResource(R.string.core_resources_role_detective_hint, a, b)
        }
        RevealFace.Impostor, RevealFace.Blank -> uiState.teammateNames()?.let {
            stringResource(R.string.core_resources_impostor_teammates, it)
        }
        RevealFace.Civilian, RevealFace.SharedWord -> null
    } ?: return
    Spacer(Modifier.height(AppDimens.spacing.md))
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        textAlign = TextAlign.Center
    )
}

/** The other impostors, for the card of one of them; null when they are not told about each other. */
private fun OfflineGameState.teammateNames(): String? {
    if (!impostorsKnowEachOther) return null
    val others = (impostorPlayerIndexes - currentRevealIndex).mapNotNull { players.getOrNull(it) }
    return others.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

private fun OfflineGameState.detectiveNames(): Pair<String, String>? {
    val (first, second) = detectivePair ?: return null
    val a = players.getOrNull(first)
    val b = players.getOrNull(second)
    return if (a != null && b != null) a to b else null
}

private fun RevealFace.icon(): ImageVector = when (this) {
    RevealFace.Impostor, RevealFace.Blank -> Icons.Outlined.TheaterComedy
    RevealFace.Jester -> Icons.Outlined.EmojiEmotions
    RevealFace.Detective -> Icons.Outlined.Search
    RevealFace.Civilian -> Icons.Outlined.Person
    RevealFace.SharedWord -> Icons.Outlined.Key
}

@StringRes
private fun RevealFace.titleRes(): Int = when (this) {
    RevealFace.Impostor -> R.string.core_resources_role_impostor
    RevealFace.Blank -> R.string.core_resources_role_blank
    RevealFace.Jester -> R.string.core_resources_role_jester
    RevealFace.Detective -> R.string.core_resources_role_detective
    RevealFace.Civilian -> R.string.core_resources_role_civilian
    RevealFace.SharedWord -> R.string.core_resources_role_your_word
}

@Composable
private fun RevealFace.containerColor(): Color = when (this) {
    RevealFace.Impostor, RevealFace.Blank -> MaterialTheme.colorScheme.errorContainer
    RevealFace.Jester, RevealFace.Detective -> MaterialTheme.colorScheme.tertiaryContainer
    RevealFace.Civilian, RevealFace.SharedWord -> MaterialTheme.colorScheme.secondaryContainer
}

@Composable
private fun RevealFace.onFaceColor(): Color = when (this) {
    RevealFace.Impostor, RevealFace.Blank -> MaterialTheme.colorScheme.onErrorContainer
    RevealFace.Jester, RevealFace.Detective -> MaterialTheme.colorScheme.onTertiaryContainer
    RevealFace.Civilian, RevealFace.SharedWord -> MaterialTheme.colorScheme.onSecondaryContainer
}

@Composable
internal fun RevealContinueButton(
    hasMoreRevealPlayers: Boolean,
    revealedCurrentCard: Boolean,
    onNextRevealPlayer: () -> Unit
) {
    PrimaryActionButton(
        text = if (hasMoreRevealPlayers) {
            stringResource(R.string.core_resources_next_player)
        } else {
            stringResource(R.string.core_resources_start_game)
        },
        onClick = onNextRevealPlayer,
        enabled = revealedCurrentCard
    )
}

@UiModePreviews
@Composable
private fun RevealChromePreview() {
    AppTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RevealHeader(playerIndex = 1, playersSize = 4, currentPlayerName = "Ana")
            RevealProgressDots(currentRevealIndex = 1, totalPlayers = 4)
            RevealGameInfoBar(totalPlayers = 4, impostorCount = 1, showImpostorCount = true)
            RevealContinueButton(hasMoreRevealPlayers = true, revealedCurrentCard = true, onNextRevealPlayer = {})
        }
    }
}

@UiModePreviews
@Composable
private fun SharedWordCardPreview() {
    val state = OfflineGameState(
        players = listOf("Ana", "Luis", "Eva", "Sol"),
        roles = mapOf(0 to PlayerRole.Impostor),
        impostorKind = ImpostorKind.SimilarWord,
        wordEntry = WordModel(word = "Tiger", clue = emptyList(), category = Categories.ANIMALS),
        similarWord = "Lion",
        revealedCurrentCard = true
    )
    AppTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            RevealCard(uiState = state, card = state.cardOf(0), rotationY = 180f, onRevealDone = {})
        }
    }
}
