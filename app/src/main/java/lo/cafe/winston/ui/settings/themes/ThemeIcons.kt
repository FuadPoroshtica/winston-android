package lo.cafe.winston.ui.settings.themes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.CrueltyFree
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.FlutterDash
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Square
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WineBar
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lo.cafe.winston.R
import lo.cafe.winston.data.theme.WinstonTheme
import lo.cafe.winston.ui.theme.toColor

/**
 * Theme icons are SF Symbol names (that's what iOS stores in `metadata.icon`). These are the ones Android can draw;
 * the picker only offers them, so themes stay compatible with Winston for iOS.
 */
object ThemeIcons {
    val all: List<Pair<String, ImageVector>> = listOf(
        "paintbrush.fill" to Icons.Filled.Brush,
        "paintpalette.fill" to Icons.Filled.Palette,
        "star.fill" to Icons.Filled.Star,
        "heart.fill" to Icons.Filled.Favorite,
        "sparkles" to Icons.Filled.AutoAwesome,
        "wand.and.stars" to Icons.Filled.AutoFixHigh,
        "moon.fill" to Icons.Filled.DarkMode,
        "moon.stars.fill" to Icons.Filled.NightsStay,
        "sun.max.fill" to Icons.Filled.LightMode,
        "cloud.fill" to Icons.Filled.Cloud,
        "bolt.fill" to Icons.Filled.Bolt,
        "flame.fill" to Icons.Filled.LocalFireDepartment,
        "drop.fill" to Icons.Filled.WaterDrop,
        "snowflake" to Icons.Filled.AcUnit,
        "umbrella.fill" to Icons.Filled.Umbrella,
        "leaf.fill" to Icons.Filled.Eco,
        "tree.fill" to Icons.Filled.Park,
        "mountain.2.fill" to Icons.Filled.Terrain,
        "globe.americas.fill" to Icons.Filled.Public,
        "pawprint.fill" to Icons.Filled.Pets,
        "bird.fill" to Icons.Filled.FlutterDash,
        "hare.fill" to Icons.Filled.CrueltyFree,
        "ladybug.fill" to Icons.Filled.BugReport,
        "cup.and.saucer.fill" to Icons.Filled.LocalCafe,
        "fork.knife" to Icons.Filled.Restaurant,
        "wineglass.fill" to Icons.Filled.WineBar,
        "birthday.cake.fill" to Icons.Filled.Cake,
        "gift.fill" to Icons.Filled.CardGiftcard,
        "music.note" to Icons.Filled.MusicNote,
        "headphones" to Icons.Filled.Headphones,
        "mic.fill" to Icons.Filled.Mic,
        "waveform" to Icons.Filled.GraphicEq,
        "gamecontroller.fill" to Icons.Filled.SportsEsports,
        "die.face.5.fill" to Icons.Filled.Casino,
        "puzzlepiece.fill" to Icons.Filled.Extension,
        "soccerball" to Icons.Filled.SportsSoccer,
        "dumbbell.fill" to Icons.Filled.FitnessCenter,
        "trophy.fill" to Icons.Filled.EmojiEvents,
        "crown.fill" to Icons.Filled.WorkspacePremium,
        "flag.fill" to Icons.Filled.Flag,
        "book.fill" to Icons.Filled.Book,
        "bookmark.fill" to Icons.Filled.Bookmark,
        "newspaper.fill" to Icons.Filled.Newspaper,
        "graduationcap.fill" to Icons.Filled.School,
        "film.fill" to Icons.Filled.Movie,
        "theatermasks.fill" to Icons.Filled.TheaterComedy,
        "tv.fill" to Icons.Filled.Tv,
        "camera.fill" to Icons.Filled.PhotoCamera,
        "photo.fill" to Icons.Filled.Image,
        "desktopcomputer" to Icons.Filled.Computer,
        "iphone" to Icons.Filled.Smartphone,
        "terminal.fill" to Icons.Filled.Terminal,
        "cpu" to Icons.Filled.Memory,
        "atom" to Icons.Filled.Science,
        "brain.head.profile" to Icons.Filled.Psychology,
        "lightbulb.fill" to Icons.Filled.Lightbulb,
        "cube.fill" to Icons.Filled.ViewInAr,
        "diamond.fill" to Icons.Filled.Diamond,
        "hexagon.fill" to Icons.Filled.Hexagon,
        "circle.fill" to Icons.Filled.Circle,
        "square.fill" to Icons.Filled.Square,
        "infinity" to Icons.Filled.AllInclusive,
        "checkmark.seal.fill" to Icons.Filled.Verified,
        "shield.fill" to Icons.Filled.Shield,
        "lock.fill" to Icons.Filled.Lock,
        "key.fill" to Icons.Filled.Key,
        "eye.fill" to Icons.Filled.Visibility,
        "face.smiling" to Icons.Filled.Mood,
        "person.fill" to Icons.Filled.Person,
        "hand.thumbsup.fill" to Icons.Filled.ThumbUp,
        "message.fill" to Icons.Filled.ChatBubble,
        "bell.fill" to Icons.Filled.Notifications,
        "clock.fill" to Icons.Filled.Schedule,
        "house.fill" to Icons.Filled.Home,
        "building.2.fill" to Icons.Filled.LocationCity,
        "map.fill" to Icons.Filled.Map,
        "airplane" to Icons.Filled.Flight,
        "sailboat.fill" to Icons.Filled.Sailing,
        "beach.umbrella.fill" to Icons.Filled.BeachAccess,
        "paperplane.fill" to Icons.Filled.RocketLaunch,
        "bag.fill" to Icons.Filled.ShoppingBag,
        "gearshape.fill" to Icons.Filled.Settings,
        "wrench.fill" to Icons.Filled.Build,
    )

    private val byName: Map<String, ImageVector> = all.toMap() + mapOf(
        "paintbrush" to Icons.Filled.Brush,
        "paintbrush.pointed.fill" to Icons.Filled.Brush,
        "swatchpalette.fill" to Icons.Filled.Palette,
        "star" to Icons.Filled.Star,
        "heart" to Icons.Filled.Favorite,
        "sparkle" to Icons.Filled.AutoAwesome,
        "moon" to Icons.Filled.DarkMode,
        "sun.max" to Icons.Filled.LightMode,
        "cloud" to Icons.Filled.Cloud,
        "bolt" to Icons.Filled.Bolt,
        "flame" to Icons.Filled.LocalFireDepartment,
        "leaf" to Icons.Filled.Eco,
        "globe" to Icons.Filled.Public,
        "globe.europe.africa.fill" to Icons.Filled.Public,
        "globe.asia.australia.fill" to Icons.Filled.Public,
        "cat.fill" to Icons.Filled.Pets,
        "dog.fill" to Icons.Filled.Pets,
        "ant.fill" to Icons.Filled.BugReport,
        "gamecontroller" to Icons.Filled.SportsEsports,
        "music.note.list" to Icons.Filled.MusicNote,
        "gearshape" to Icons.Filled.Settings,
        "checkmark.seal" to Icons.Filled.Verified,
    )

    fun vector(name: String): ImageVector = byName[name] ?: byName[name.removeSuffix(".fill")] ?: Icons.Filled.Brush
}

/** Port of the `ThemeNavLink` tile: the theme's icon on its color, or Winston for the default theme. */
@Composable
fun ThemeTile(theme: WinstonTheme, size: Dp = 52.dp, corner: Dp = 16.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(theme.metadata.color.toColor()),
        contentAlignment = Alignment.Center,
    ) {
        if (theme.isDefault) {
            Image(painterResource(R.drawable.winston_flat), contentDescription = null, modifier = Modifier.height(size * (36f / 52f)))
        } else {
            Icon(ThemeIcons.vector(theme.metadata.icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.46f))
        }
    }
}
