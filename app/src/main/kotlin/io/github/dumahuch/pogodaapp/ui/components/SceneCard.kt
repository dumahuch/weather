package io.github.dumahuch.pogodaapp.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.pogodaText

/*
 * Карточки ошибок со сценкой (макет «Единый вид», доски 17 и 18, приняты Димой 27.12.2026): сверху или слева нарисованная
 * картинка из той же бумаги, что небо, под ней название, что случилось и что делать. Шутка только в картинке. Карточка
 * светлая и непрозрачная при любом небе, поэтому цвета текста свои, а не из палитры неба.
 */

/** Сценка: картинка на всю ширину карточки [wide] и, для поиска, узкая [side] слева от текста. */
enum class Scene(@param:DrawableRes val wide: Int, @param:DrawableRes val side: Int? = null) {
    NoNetwork(R.drawable.scene_no_network, R.drawable.side_no_network),
    PlaceLost(R.drawable.scene_place_lost),
    Radar(R.drawable.scene_radar),
    CityNotFound(R.drawable.scene_city_not_found, R.drawable.side_city_not_found),
}

/** Действие на карточке: подпись и что делать. */
class SceneAction(val label: String, val onClick: () -> Unit)

private val SceneShape = RoundedCornerShape(24.dp)
private val SideShape = RoundedCornerShape(22.dp)
private val CardFill = Color.White
private val SideFill = Color.White.copy(alpha = 0.66f)
private val CardInk = Color(0xFF14202E)
private val CardInk2 = Color(0xFF44525F)
private val QuietButton = Color(0xFFDDE5EA)

/** Высота картинки; шире [MaxWidth] карточка не растёт, чтобы картинка не обрезалась сверху и снизу. */
private val PictureHeight = 170.dp
private val MaxWidth = 420.dp
private val SideWidth = 110.dp
private val SideMinHeight = 176.dp

/** Уже этой ширины текста (на единицу размера шрифта) боковая картинка убирается: рядом с ней рвались бы слова. */
private val SideTextWidth = 150.dp

/** Высота нарисованной кнопки: на большой карточке и на низкой. */
private val ButtonHeight = 44.dp
private val SideButtonHeight = 36.dp

/** Карточка с картинкой сверху: [primary] тёмная кнопка, [secondary] серая рядом с ней. */
@Composable
fun SceneCard(
    scene: Scene,
    title: String,
    text: String,
    primary: SceneAction,
    modifier: Modifier = Modifier,
    secondary: SceneAction? = null,
    /** Отдать картинке только то, что осталось от текста и кнопок: для места с известной высотой и без прокрутки. */
    shrinkPicture: Boolean = false,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = MaxWidth)
                .fillMaxWidth()
                .shadow(8.dp, SceneShape)
                .clip(SceneShape)
                .background(CardFill),
        ) {
            Image(
                painterResource(scene.wide),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = (if (shrinkPicture) Modifier.weight(1f, fill = false) else Modifier).fillMaxWidth().height(PictureHeight),
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = pogodaText(18f, 600, color = CardInk, lineHeight = 1.25f), modifier = Modifier.semantics { heading() })
                Text(text, style = pogodaText(14f, 500, color = CardInk2, lineHeight = 1.45f))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SceneButton(primary, CardInk, Color.White)
                    if (secondary != null) SceneButton(secondary, QuietButton, CardInk)
                }
            }
        }
    }
}

/** Низкая карточка с картинкой слева (поиск): помещается над клавиатурой. */
@Composable
fun SideSceneCard(scene: Scene, title: String, text: String, action: SceneAction, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val picture = scene.side?.takeIf { maxWidth - SideWidth >= SideTextWidth * fontScale }
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(SideShape)
                .background(SideFill),
        ) {
            if (picture != null) {
                // Картинка красится фоном: своей высоты у неё нет, она растёт вместе с текстом.
                Box(
                    Modifier
                        .width(SideWidth)
                        .fillMaxHeight()
                        .paint(painterResource(picture), sizeToIntrinsics = false, contentScale = ContentScale.Crop),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = SideMinHeight)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, style = pogodaText(16f, 600, color = CardInk, lineHeight = 1.25f), modifier = Modifier.semantics { heading() })
                Text(text, style = pogodaText(13f, 500, color = CardInk, lineHeight = 1.4f))
                SceneButton(action, CardInk, Color.White, SideButtonHeight)
            }
        }
    }
}

/** Кнопка карточки: рисуется не ниже [height], нажимается областью не меньше 48 dp. */
@Composable
private fun SceneButton(action: SceneAction, fill: Color, ink: Color, height: Dp = ButtonHeight) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .focusRing(CapsuleShape)
            .clickable(role = Role.Button, onClick = action.onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .heightIn(min = height)
                .background(fill, CapsuleShape)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(action.label, style = pogodaText(14f, 600, color = ink))
        }
    }
}
