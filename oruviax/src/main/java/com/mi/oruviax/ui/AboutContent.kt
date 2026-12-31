package com.mi.oruviax.ui

import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.icons
import com.mi.oruviax.ui.donation.DonationGreetingDialog
import com.mi.oruviax.ui.navigation.Page

@Composable
internal fun rememberAboutLink(): (String) -> Unit {
    val context = LocalContext.current
    val handler = LocalUriHandler.current
    return remember(context, handler) {
        { url ->
            try {
                handler.openUri(url)
            } catch (_: IllegalArgumentException) {
                Toast.makeText(context, R.string.about_link_unavailable, Toast.LENGTH_SHORT).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, R.string.about_link_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun ColumnScope.AboutContent(kit: UiKit, navigate: (Page) -> Unit) {
    val open = rememberAboutLink()
    var showDonation by rememberSaveable { mutableStateOf(false) }
    kit.ContentCard { VersionCard(kit.palette) }
    kit.Group(null, listOf<Slot>(
        { kit.JumpItem(stringResource(R.string.update), "") { navigate(Page.Update) } },
        { kit.JumpItem(stringResource(R.string.app_settings), "") { navigate(Page.AppSettings) } },
    ))
    kit.Group(null, listOf<Slot>(
        {
            kit.AboutRow(R.drawable.oruviax_about_avatar, R.string.about_author_name, R.string.about_author) {
                open("https://github.com/MiToverG422")
            }
        },
        {
            kit.AboutRow(R.drawable.oruviax_about_telegram, R.string.about_channels_and_groups) {
                navigate(Page.ChannelsAndGroups)
            }
        },
        {
            kit.AboutRow(R.drawable.oruviax_about_contributors, R.string.about_contributors) {
                navigate(Page.Contributors)
            }
        },
        {
            kit.AboutRow(R.drawable.oruviax_about_references, R.string.about_credits, R.string.about_credits_hint) {
                navigate(Page.References)
            }
        },
        {
            kit.AboutRow(R.drawable.oruviax_about_github, R.string.about_repository, R.string.about_repository_hint) {
                open(ProjectLinks.GITHUB)
            }
        },
        {
            kit.AboutRow(R.drawable.oruviax_about_donation, R.string.about_donate_title) {
                showDonation = true
            }
        },
    ))
    DonationGreetingDialog(kit, showDonation, onDismiss = { showDonation = false }) {
        navigate(Page.Donation)
    }
}

@Composable
internal fun ChannelsAndGroupsPage(kit: UiKit, back: () -> Unit) {
    val open = rememberAboutLink()
    fun telegramRow(@StringRes title: Int, @StringRes summary: Int, url: String): Slot = {
        kit.AboutRow(R.drawable.telegram_logo, title, summary) { open(url) }
    }
    kit.Frame(stringResource(R.string.about_channels_and_groups), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding) {
            kit.Group(null, listOf(
                telegramRow(R.string.about_news, R.string.about_news_hint, ProjectLinks.TELEGRAM_NEWS),
                telegramRow(R.string.about_ci, R.string.about_ci_hint, ProjectLinks.TELEGRAM_CI),
                telegramRow(R.string.about_chat, R.string.about_chat_hint, ProjectLinks.TELEGRAM_CHAT),
            ))
        }
    }
}

@Composable
private fun UiKit.AboutRow(
    @DrawableRes icon: Int, @StringRes title: Int, @StringRes summary: Int? = null, click: () -> Unit,
) {
    Item(
        title = stringResource(title), summary = summary?.let { stringResource(it) }, onClick = click,
        leading = {
            when (icon) {
                R.drawable.oruviax_about_avatar ->
                    Image(painterResource(icon), null, Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)))
                R.drawable.telegram_logo -> Image(painterResource(icon), null, Modifier.size(24.dp))
                else -> Image(painterResource(icon), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(palette.foreground))
            }
        },
        trailing = { Chevron() },
    )
}

@Composable
private fun VersionCard(colors: Palette) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(LocalAppearance.current.icons.logo), null,
            Modifier.size(62.dp).clip(RoundedCornerShape(18.dp))
                .background(colors.foreground.copy(alpha = .08f)),
        )
        Spacer(Modifier.height(8.dp))
        OruviaXWordmark(colors.foreground, Modifier.size(104.dp, 29.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                val now = SystemClock.elapsedRealtime()
                taps = if (now - lastTap <= 1500L) taps + 1 else 1
                lastTap = now
                if (taps == 5) {
                    expanded = !expanded
                    taps = 0
                }
            }.padding(horizontal = 8.dp),
            color = colors.secondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercaseChar() },
            Modifier.background(if (BuildConfig.DEBUG) Color(0xffffc928) else Color(0xff34c759), CircleShape)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            color = if (BuildConfig.DEBUG) Color(0xff3b2a00) else Color.White,
            fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 14.sp,
        )
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(260)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(140)),
        ) {
            AboutVersionDetails(colors)
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.about_description), color = colors.secondary, textAlign = TextAlign.Center,
            fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun AboutVersionDetails(colors: Palette) {
    @Composable fun Detail(@StringRes label: Int, value: String) {
        Text(
            "${stringResource(label)}: $value", textAlign = TextAlign.Center,
            color = colors.secondary, fontSize = 11.sp, lineHeight = 16.sp,
        )
        Spacer(Modifier.height(2.dp))
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.fillMaxWidth().height(.5.dp).background(colors.foreground.copy(alpha = .12f)))
        Spacer(Modifier.height(8.dp))
        Detail(R.string.info_version, "${BuildConfig.VERSION_NAME} (${BuildConfig.APP_VERSION_CODE_LABEL})")
        Detail(R.string.build_type, BuildConfig.BUILD_TYPE)
        Detail(R.string.info_package_name, BuildConfig.APPLICATION_ID)
        Detail(R.string.about_detail_build_time, BuildConfig.APP_BUILD_TIME)
        Detail(R.string.about_detail_build_timestamp, BuildConfig.APP_BUILD_TIMESTAMP.toString())
        Detail(R.string.onextbox_reference_yukihook_api_title, BuildConfig.YUKIHOOK_VERSION)
        Detail(R.string.onextbox_reference_xposed_api_title, BuildConfig.LIBXPOSED_API_VERSION)
    }
}
