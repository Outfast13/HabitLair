@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.habitlair.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.launch

private const val WALLET_USDT_BEP20 = "0x512bB9B950d4b6176f2142F315A7aC6C6E45ACAa"
private const val WALLET_SOLANA = "JCD81S9xs5a8jhkbBHuoXMFuDC4whVg1Z7jgkpYvkB56"
private const val WALLET_BITCOIN = "bc1qvh7c26gfcnsn6c8u8prpgpfqp3u56xnm4sd5ye"

/** One supported coin / network. */
private data class CryptoOption(
    val tab: String,
    val title: String,
    val address: String,
    val warning: String,
    val badge: String,
    val badgeColor: Color
)

private val cryptoOptions = listOf(
    CryptoOption("USDT · BEP20", "USDT (BNB Smart Chain / BEP20)", WALLET_USDT_BEP20, "Send USDT on BNB Smart Chain (BEP20) only", "₮", Color(0xFF26A17B)),
    CryptoOption("Solana", "Solana (SOL)", WALLET_SOLANA, "Send SOL or USDC on Solana network only", "◎", Color(0xFF7B3FE4)),
    CryptoOption("Bitcoin", "Bitcoin (BTC)", WALLET_BITCOIN, "Send BTC on Bitcoin Mainnet only", "₿", Color(0xFFF7931A))
)

// ------------------------------------------------------------------------------------------------
// Weekly banner (shown on the Today screen)
// ------------------------------------------------------------------------------------------------

@Composable
fun DonationBanner(onDonate: () -> Unit, onNoBegging: () -> Unit, onClose: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Enjoying the app? Support ongoing development!",
                    Modifier.weight(1f).padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                IconButton(onClose) { Icon(Icons.Filled.Close, "Dismiss for a week", tint = MaterialTheme.colorScheme.onSecondaryContainer) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onDonate, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) { Text("Donate") }
                TextButton(onNoBegging) { Text("No Begging", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Donation screen
// ------------------------------------------------------------------------------------------------

private fun copyAddress(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Wallet address", text))
}

@Composable
fun DonationScreen(nav: NavController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var selected by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text("Support & Donate") },
                navigationIcon = {
                    FilledTonalIconButton({ nav.popBackStack() }, Modifier.padding(start = 8.dp)) { Icon(Icons.Filled.Close, "Close") }
                }
            )
        }
    ) { pv ->
        Column(
            Modifier.padding(pv).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Thank you for even thinking about this 💛", style = MaterialTheme.typography.titleLarge)
            Text(
                "Donations are completely optional. HabitLair stays fully usable without them, and every contribution just helps me keep building and improving it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cryptoOptions.forEachIndexed { i, o -> FilterChip(selected == i, { selected = i }, { Text(o.tab) }) }
            }
            Crossfade(selected, label = "crypto") { i ->
                val o = cryptoOptions[i]
                CryptoCard(
                    o,
                    onCopy = {
                        copyAddress(ctx, o.address)
                        scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar("Address copied!") }
                    },
                    onShare = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "${o.title} address: ${o.address}")
                        ctx.startActivity(Intent.createChooser(send, "Share address"))
                    }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CryptoCard(o: CryptoOption, onCopy: () -> Unit, onShare: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(o.title, style = MaterialTheme.typography.titleMedium)
        Surface(shape = RoundedCornerShape(28.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    QrCode(o.address, Modifier.fillMaxWidth())
                    Box(Modifier.size(58.dp).background(Color.White, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(o.badgeColor), contentAlignment = Alignment.Center) {
                            Text(o.badge, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    o.address,
                    color = Color.Black,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFF33281F), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Warning, null, tint = Color(0xFFF2A33A), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(o.warning, color = Color(0xFFF5E6D3), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onCopy, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.Filled.ContentCopy, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Copy Address")
            }
            FilledTonalButton(onShare, Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.Filled.Share, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share")
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// QR code, generated on the device from the address string (dotted style with rounded finder squares)
// ------------------------------------------------------------------------------------------------

private fun buildQr(text: String): Array<BooleanArray> {
    val hints = mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
        EncodeHintType.MARGIN to 0,
        EncodeHintType.CHARACTER_SET to "UTF-8"
    )
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1, hints)
    val n = m.width
    return Array(n) { r -> BooleanArray(n) { c -> m.get(c, r) } }
}

@Composable
fun QrCode(content: String, modifier: Modifier = Modifier) {
    val grid = remember(content) { buildQr(content) }
    val n = grid.size
    Canvas(modifier.aspectRatio(1f)) {
        val cell = size.width / n
        val finder = 7
        fun inFinder(r: Int, c: Int) = (r < finder && c < finder) || (r < finder && c >= n - finder) || (r >= n - finder && c < finder)
        val logoFrom = (n * 0.38f).toInt()
        val logoTo = n - logoFrom
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (!grid[r][c] || inFinder(r, c)) continue
                if (r in logoFrom until logoTo && c in logoFrom until logoTo) continue
                drawCircle(Color.Black, cell * 0.46f, Offset((c + 0.5f) * cell, (r + 0.5f) * cell))
            }
        }
        listOf(0 to 0, 0 to n - finder, n - finder to 0).forEach { (r0, c0) ->
            val x = c0 * cell
            val y = r0 * cell
            drawRoundRect(Color.Black, Offset(x + cell / 2f, y + cell / 2f), Size(6 * cell, 6 * cell), CornerRadius(2.2f * cell), style = Stroke(cell))
            drawRoundRect(Color.Black, Offset(x + 2 * cell, y + 2 * cell), Size(3 * cell, 3 * cell), CornerRadius(cell))
        }
    }
}

// ------------------------------------------------------------------------------------------------
// "No Begging" guilt-trip screen
// ------------------------------------------------------------------------------------------------

@Composable
fun NoBeggingScreen(nav: NavController) {
    val container = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {},
                navigationIcon = { FilledTonalIconButton({ nav.popBackStack() }, Modifier.padding(start = 8.dp)) { Icon(Icons.Filled.Close, "Close") } }
            )
        }
    ) { pv ->
        Column(
            Modifier.padding(pv).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text("😭", fontSize = 88.sp)
            Text(
                """
                Wait—before you crush my dreams: I built this entire app from scratch hoping to fund my future Rolex, garage of supercars, and convincing someone's parents to let me marry their daughter.

                The banner literally shows up ONCE A WEEK. Just let me dream 😭😭💔
                """.trimIndent(),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    scope.launch { container.settings.update { it.copy(lastBannerAt = System.currentTimeMillis()) } }
                    nav.navigate("donate") { popUpTo("nobegging") { inclusive = true } }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("Take my money instead 💸", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            FilledTonalButton(
                onClick = {
                    scope.launch { container.settings.update { it.copy(lastBannerAt = System.currentTimeMillis(), bannerDisabled = false) } }
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Okay fine, keep the weekly banner") }
            TextButton(onClick = {
                scope.launch { container.settings.update { it.copy(bannerDisabled = true) } }
                Toast.makeText(ctx, "Weekly reminders disabled. You can still donate anytime in Settings!", Toast.LENGTH_LONG).show()
                nav.popBackStack()
            }) { Text("Turn it off permanently", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(16.dp))
        }
    }
}
