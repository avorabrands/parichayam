@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parichayam.cafe.data.model.RestaurantInfo
import com.parichayam.cafe.ui.AuthViewModel
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import com.parichayam.cafe.util.findActivity
import com.parichayam.cafe.util.normalizeIndianMobile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val heroBrush = Brush.radialGradient(listOf(Color(0xFF154530), BrandForest, ForestDark), radius = 1400f)

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val scale = remember { Animatable(0.72f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, tween(750, easing = FastOutSlowInEasing)) }
        alpha.animateTo(1f, tween(700))
        delay(650)
        onDone()
    }
    LightStatusBarIcons()
    Box(Modifier.fillMaxSize().background(heroBrush), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(scale.value)) {
            BrandLogo(104.dp, GoldLight)
            Spacer(Modifier.height(22.dp))
            Text("PARICHAYAM", style = MaterialTheme.typography.displaySmall, fontFamily = Cinzel, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 3.sp)
            Text("CAFE & RESTAURANT", style = MaterialTheme.typography.labelLarge, color = Gold, letterSpacing = 4.sp, modifier = Modifier.alpha(alpha.value))
            Spacer(Modifier.height(18.dp))
            Text("Taste Tradition. Feel at Home.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .8f), modifier = Modifier.alpha(alpha.value))
        }
    }
}

private data class Slide(val image: String, val title: String, val text: String)

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val slides = listOf(
        Slide("file:///android_asset/brand/hero.jpg", "Discover delicious food", "Authentic Hyderabadi dum biryani, starters and milkshakes from Parichayam's kitchen in Angallu."),
        Slide("file:///android_asset/menu/chicken-dum-biryani.jpg", "Order fresh food easily", "Browse the full menu, add to cart and pay by UPI, card or cash in a few taps."),
        Slide("file:///android_asset/brand/spread.png", "Delivery or takeaway", "Free delivery anywhere in Angallu, or pick up hot from the restaurant."),
    )
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onFinish) { Text("Skip") }
        }
        HorizontalPager(pager, modifier = Modifier.weight(1f)) { i ->
            val s = slides[i]
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FoodImage(s.image, null, Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)))
                Spacer(Modifier.height(28.dp))
                Text(s.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(s.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
            repeat(slides.size) { i ->
                Box(Modifier.padding(4.dp).height(8.dp).width(if (pager.currentPage == i) 24.dp else 8.dp).clip(CircleShape)
                    .background(if (pager.currentPage == i) Gold else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        PrimaryButton(
            text = if (pager.currentPage == slides.lastIndex) "Get started" else "Next",
            onClick = { if (pager.currentPage == slides.lastIndex) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}

/** Mobile number + OTP login. Guests can go back and keep browsing. */
@Composable
fun LoginScreen(vm: AuthViewModel, onBack: () -> Unit, onLoggedIn: (needsProfile: Boolean) -> Unit) {
    val ui by vm.ui.collectAsState()
    val user by vm.user.collectAsState()
    val profile by vm.profile.collectAsState()
    val loaded by vm.profileLoaded.collectAsState()
    val activity = LocalContext.current.findActivity()
    var phone by remember { mutableStateOf(ui.phone) }
    var code by remember { mutableStateOf("") }

    LaunchedEffect(user, loaded, profile) {
        if (user != null && loaded) { onLoggedIn(profile?.name.isNullOrBlank() || (vm.needsMobile && profile?.mobile.isNullOrBlank())); vm.reset() }
    }
    // Our own SMS sender: Android asks once "Allow Parichayam to read this message?" and fills the code in.
    // Needs no SMS permission. (Firebase phone auth fills the code in by itself.)
    val ctx = LocalContext.current
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val sms = r.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
        Regex("""\b(\d{6})\b""").find(sms)?.groupValues?.get(1)?.let { code = it; vm.verify(it) }
    }
    // Truecaller one-tap (shown only when Truecaller is installed and the app key is set)
    LaunchedEffect(Unit) { com.parichayam.cafe.data.repo.TruecallerLogin.init(ctx) }
    val tcUsable by vm.truecallerUsable.collectAsState()
    val tcLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        activity?.let { com.parichayam.cafe.data.repo.TruecallerLogin.onActivityResult(it, r.resultCode, r.data) }
    }

    DisposableEffect(ui.step, ui.serverOtp, ui.sends) {
        if (ui.step != 1 || !ui.serverOtp) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = i.extras ?: return
                val status = BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_STATUS, Status::class.java) ?: return
                if (status.statusCode != CommonStatusCodes.SUCCESS) return
                val ask = BundleCompat.getParcelable(extras, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java) ?: return
                runCatching { consent.launch(ask) }
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION), SmsRetriever.SEND_PERMISSION, null, ContextCompat.RECEIVER_EXPORTED)
        SmsRetriever.getClient(ctx).startSmsUserConsent(null)
        onDispose { runCatching { ctx.unregisterReceiver(receiver) } }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).imePadding()) {
        LightStatusBarIcons()
        Box(Modifier.fillMaxWidth().background(heroBrush).statusBarsPadding().padding(24.dp)) {
            Column {
                TextButton(onClick = onBack, colors = ButtonDefaults.textButtonColors(contentColor = GoldLight)) { Text("Continue as guest") }
                Spacer(Modifier.height(12.dp))
                BrandLogo(64.dp, GoldLight)
                Spacer(Modifier.height(16.dp))
                Text("Welcome to Parichayam", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text("Log in to order, track and book.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .85f))
                Spacer(Modifier.height(12.dp))
            }
        }
        Column(Modifier.padding(24.dp)) {
            if (ui.step == 0) {
                Text("Mobile number", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                    prefix = { Text("+91 ") }, singleLine = true, placeholder = { Text("10-digit number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                    textStyle = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("We'll send a one-time code by SMS.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(20.dp))
                val valid = normalizeIndianMobile(phone) != null
                PrimaryButton("Send OTP", onClick = { activity?.let { vm.sendCode(it, normalizeIndianMobile(phone)!!) } }, enabled = valid, loading = ui.loading)
                val googleOn = remember { com.parichayam.cafe.data.repo.GoogleLogin.available(ctx) }
                if (googleOn || tcUsable) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f))
                        Text("  or  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(Modifier.weight(1f))
                    }
                }
                if (googleOn) {
                    OutlinedButton(
                        onClick = { activity?.let { vm.googleLogin(it) } },
                        enabled = !ui.loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(androidx.compose.ui.res.painterResource(com.parichayam.cafe.R.drawable.ic_google), null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Continue with Google", style = MaterialTheme.typography.titleSmall)
                    }
                    if (tcUsable) Spacer(Modifier.height(10.dp))
                }
                if (tcUsable) {
                    OutlinedButton(
                        onClick = { activity?.let { com.parichayam.cafe.data.repo.TruecallerLogin.start(it, tcLauncher) } },
                        enabled = !ui.loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Call, null, tint = Color(0xFF0087FF), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Continue with Truecaller", style = MaterialTheme.typography.titleSmall)
                    }
                    Text("No OTP needed if Truecaller is set up on this phone.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            } else {
                Text("Enter the 6-digit code", style = MaterialTheme.typography.titleMedium)
                Text("Sent to +91 ${ui.phone}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code, onValueChange = { code = it.filter(Char::isDigit).take(6); if (code.length == 6) vm.verify(code) },
                    singleLine = true, placeholder = { Text("••••••") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 8.sp), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                PrimaryButton("Verify & continue", onClick = { vm.verify(code) }, enabled = code.length == 6, loading = ui.loading)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { vm.editPhone(); code = "" }) { Text("Change number") }
                    TextButton(enabled = ui.secondsLeft == 0 && !ui.loading, onClick = { activity?.let { vm.sendCode(it, ui.phone, resend = true) } }) {
                        Text(if (ui.secondsLeft > 0) "Resend in ${ui.secondsLeft}s" else "Resend code")
                    }
                }
            }
            ui.error?.let { Spacer(Modifier.height(16.dp)); ErrorBanner(it) }
            Spacer(Modifier.height(24.dp))
            Text("By continuing you agree to our Terms and Privacy Policy.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun RegisterScreen(vm: AuthViewModel, onDone: () -> Unit) {
    val profile by vm.profile.collectAsState()
    // Google accounts bring a name and email; phone logins start empty.
    val account = remember { com.parichayam.cafe.data.remote.Backend.takeIf { it.ready }?.auth?.currentUser }
    var name by remember { mutableStateOf(profile?.name?.takeIf { it.isNotBlank() } ?: account?.displayName.orEmpty()) }
    var email by remember { mutableStateOf(profile?.email?.takeIf { it.isNotBlank() } ?: account?.email.orEmpty()) }
    val askMobile = remember { vm.needsMobile }
    var mobile by remember { mutableStateOf(profile?.mobile.orEmpty()) }
    val mobileOk = !askMobile || normalizeIndianMobile(mobile) != null
    var saving by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    // Profile arriving late (slow network): fill in what's saved, and leave if nothing is missing after all.
    LaunchedEffect(profile) {
        val p = profile ?: return@LaunchedEffect
        if (mobile.isBlank() && p.mobile.isNotBlank()) mobile = p.mobile
        if (name.isBlank() && p.name.isNotBlank()) name = p.name
        if (p.name.isNotBlank() && (!askMobile || p.mobile.isNotBlank()) && !saving && !finished) { finished = true; onDone() }
    }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // Can't skip this step: name (and, for Google logins, mobile) are required to order.
    androidx.activity.compose.BackHandler(enabled = profile?.name.isNullOrBlank() || (askMobile && profile?.mobile.isNullOrBlank())) { }
    val emailOk = email.isBlank() || android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        BrandLogo(56.dp)
        Spacer(Modifier.height(20.dp))
        Text(if (profile?.name.isNullOrBlank()) "Tell us your name" else "Edit profile", style = MaterialTheme.typography.headlineMedium)
        Text("So the restaurant knows who the order is for.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
        Spacer(Modifier.height(12.dp))
        if (askMobile) {
            OutlinedTextField(
                mobile, { mobile = it.filter(Char::isDigit).take(10) }, label = { Text("Mobile number") }, prefix = { Text("+91 ") },
                singleLine = true, isError = mobile.isNotEmpty() && !mobileOk, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(if (mobile.isNotEmpty() && !mobileOk) "Enter a valid 10-digit mobile number" else "Required, so the restaurant and delivery partner can call you") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(12.dp))
        }
        OutlinedTextField(email, { email = it.take(80) }, label = { Text("Email (optional)") }, singleLine = true, isError = !emailOk, modifier = Modifier.fillMaxWidth(),
            supportingText = { Text(if (emailOk) "For order receipts from the payment gateway" else "Enter a valid email or leave it empty") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done))
        error?.let { Spacer(Modifier.height(12.dp)); ErrorBanner(it) }
        Spacer(Modifier.height(24.dp))
        PrimaryButton("Save", enabled = name.trim().length >= 2 && emailOk && mobileOk, loading = saving, onClick = {
            scope.launch {
                saving = true
                error = vm.saveProfile(name, email, if (askMobile) normalizeIndianMobile(mobile) else null)
                saving = false; if (error == null && !finished) { finished = true; onDone() }
            }
        })
    }
}

@Composable
fun AboutBrandHeader(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(heroBrush).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BrandLogo(72.dp, GoldLight)
        Spacer(Modifier.height(12.dp))
        Text("PARICHAYAM", style = MaterialTheme.typography.headlineMedium, fontFamily = Cinzel, fontWeight = FontWeight.Bold, color = Color.White)
        Text("CAFE & RESTAURANT", style = MaterialTheme.typography.labelMedium, color = Gold, letterSpacing = 3.sp)
        Spacer(Modifier.height(8.dp))
        Text(RestaurantInfo.TAGLINE, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .8f), textAlign = TextAlign.Center)
    }
}
