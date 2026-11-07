package kz.siva.app.ui.screens

import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Prefs
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.ApiException
import kz.siva.app.net.MeResp
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

enum class AuthMode { LOGIN, REGISTER, CODE, RESET, RESET_CODE }

data class AuthUi(
    val mode: AuthMode = AuthMode.LOGIN,
    val busy: Boolean = false,
    val error: String? = null,
    val errorCode: String? = null,
    val info: String? = null,
    val done: MeResp? = null,
    val resendIn: Int = 0,
)

/** The email sign-in flows of account-email.tsx, against the same endpoints (docs/api/email-auth.md). */
class SignInViewModel(private val account: AccountRepository, private val settings: Prefs) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUi())
    val ui = _ui.asStateFlow()
    var email = ""; var password = ""

    fun mode(m: AuthMode) { _ui.value = _ui.value.copy(mode = m, error = null, errorCode = null, info = null) }

    /** local checks before a request; server rules win (common passwords etc.) */
    fun localError(mode: AuthMode, email: String, password: String, code: String): String? {
        val l = settings.value.lang
        if (mode != AuthMode.CODE && mode != AuthMode.RESET_CODE && !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim()))
            return l.t("Email адресі дұрыс емес.", "Неверный email.", "Invalid email.")
        if ((mode == AuthMode.REGISTER || mode == AuthMode.RESET_CODE) && password.length < 8)
            return l.t("Құпиясөз кемінде 8 таңба.", "Пароль — минимум 8 символов.", "Password: at least 8 characters.")
        if (mode == AuthMode.LOGIN && password.isEmpty()) return l.t("Құпиясөзді жазыңыз.", "Введите пароль.", "Enter your password.")
        if ((mode == AuthMode.CODE || mode == AuthMode.RESET_CODE) && !Regex("^\\d{6}$").matches(code.trim()))
            return l.t("Хаттағы 6 таңбалы кодты жазыңыз.", "Введите 6-значный код из письма.", "Enter the 6-digit code from the email.")
        return null
    }

    private fun run(block: suspend () -> Unit) {
        _ui.value = _ui.value.copy(busy = true, error = null, errorCode = null, info = null)
        viewModelScope.launch {
            try { block() } catch (e: ApiException) {
                if (e.code == "email_not_verified") {
                    _ui.value = _ui.value.copy(mode = AuthMode.CODE, info = settings.value.lang.t("Адрес әлі расталмаған: поштаңызға жаңа код жіберілді.",
                        "Адрес ещё не подтверждён: на почту отправлен новый код.", "Your address is not confirmed yet: a new code was sent."))
                    startTimer()
                } else _ui.value = _ui.value.copy(error = e.message, errorCode = e.code)
            } finally { _ui.value = _ui.value.copy(busy = false) }
        }
    }

    private fun startTimer() = viewModelScope.launch {
        _ui.value = _ui.value.copy(resendIn = 60)
        while (_ui.value.resendIn > 0) { delay(1000); _ui.value = _ui.value.copy(resendIn = _ui.value.resendIn - 1) }
    }

    private fun sentInfo() = settings.value.lang.t("Поштаңызды тексеріңіз: 6 таңбалы код жіберілді (15 минут жарамды).",
        "Проверьте почту: отправлен 6-значный код (действует 15 минут).", "Check your inbox: a 6-digit code was sent (valid 15 minutes).")

    fun submit(mode: AuthMode, email: String, password: String, code: String) {
        localError(mode, email, password, code)?.let { _ui.value = _ui.value.copy(error = it, errorCode = "local"); return }
        this.email = email.trim(); if (mode != AuthMode.CODE) this.password = password
        when (mode) {
            AuthMode.LOGIN -> run { _ui.value = _ui.value.copy(done = account.login(email, password)) }
            AuthMode.REGISTER -> run { account.register(email, password, settings.value.lang.serverLang); _ui.value = _ui.value.copy(mode = AuthMode.CODE, info = sentInfo()); startTimer() }
            AuthMode.CODE -> run { _ui.value = _ui.value.copy(done = account.verify(this.email, code, this.password)) }
            AuthMode.RESET -> run { account.resetRequest(email); _ui.value = _ui.value.copy(mode = AuthMode.RESET_CODE, info = sentInfo()); startTimer() }
            AuthMode.RESET_CODE -> run { _ui.value = _ui.value.copy(done = account.resetConfirm(this.email, code, password)) }
        }
    }

    fun resend() = run {
        account.resend(email, if (_ui.value.mode == AuthMode.RESET_CODE) "reset_password" else "verify_email")
        _ui.value = _ui.value.copy(info = sentInfo()); startTimer()
    }
}

@Composable
fun SignInScreen(nav: NavController, vm: SignInViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Siva.c
    var email by remember { mutableStateOf(vm.email) }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(ui.done) {
        val d = ui.done ?: return@LaunchedEffect
        if (d.needsConsent) nav.navigate(Routes.CONSENT) { popUpTo(Routes.SIGNIN) { inclusive = true } } else nav.popBackStack()
    }
    val m = ui.mode
    Column(Modifier.fillMaxSize()) {
        TopBar(when (m) {
            AuthMode.LOGIN -> tr("Кіру", "Вход", "Sign in"); AuthMode.REGISTER -> tr("Тіркелу", "Регистрация", "Sign up")
            AuthMode.CODE -> tr("Поштаны растау", "Подтверждение почты", "Confirm email"); else -> tr("Құпиясөзді қалпына келтіру", "Восстановление пароля", "Reset password")
        }, onBack = { if (m == AuthMode.LOGIN || m == AuthMode.REGISTER) nav.popBackStack() else vm.mode(AuthMode.LOGIN) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { BrandMark(36.dp); Spacer(Modifier.width(10.dp)); Text("SIVA", style = MaterialTheme.typography.titleLarge, color = c.text) }
            if (m == AuthMode.LOGIN || m == AuthMode.REGISTER) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Кіру", "Вход", "Sign in"), m == AuthMode.LOGIN, { vm.mode(AuthMode.LOGIN) }, modifier = Modifier.testTag("tab-login"))
                Chip(tr("Тіркелу", "Регистрация", "Sign up"), m == AuthMode.REGISTER, { vm.mode(AuthMode.REGISTER) }, modifier = Modifier.testTag("tab-register"))
            }
            when (m) {
                AuthMode.LOGIN, AuthMode.REGISTER, AuthMode.RESET -> {
                    SField(email, { email = it }, "Email", keyboard = KeyboardType.Email, modifier = Modifier.testTag("email"))
                    if (m != AuthMode.RESET) SField(password, { password = it }, tr("Құпиясөз", "Пароль", "Password"), keyboard = KeyboardType.Password,
                        visual = if (show) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.testTag("password"),
                        trailing = { LinkButton(if (show) tr("Жасыру", "Скрыть", "Hide") else tr("Көрсету", "Показать", "Show"), { show = !show }) })
                    if (m == AuthMode.REGISTER) Text(tr("Кемінде 8 таңба; жиі қолданылатын құпиясөз бен email-ге ұқсас құпиясөз қабылданбайды.",
                        "Минимум 8 символов; частые пароли и пароль, похожий на email, не принимаются.",
                        "At least 8 characters; common passwords and ones like your email are refused."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                AuthMode.CODE, AuthMode.RESET_CODE -> {
                    Text(tr("Код жіберілген адрес: ", "Код отправлен на: ", "Code sent to: ") + vm.email, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    SField(code, { code = it.filter(Char::isDigit).take(6) }, tr("6 таңбалы код", "6-значный код", "6-digit code"), keyboard = KeyboardType.NumberPassword, modifier = Modifier.testTag("code"))
                    if (m == AuthMode.RESET_CODE) SField(password, { password = it }, tr("Жаңа құпиясөз", "Новый пароль", "New password"), keyboard = KeyboardType.Password,
                        visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = { LinkButton(if (show) tr("Жасыру", "Скрыть", "Hide") else tr("Көрсету", "Показать", "Show"), { show = !show }) })
                    if (m == AuthMode.CODE && vm.password.isEmpty()) SField(password, { password = it; vm.password = it }, tr("Тіркелгендегі құпиясөз", "Пароль при регистрации", "Your sign-up password"),
                        keyboard = KeyboardType.Password, visual = PasswordVisualTransformation())
                }
            }
            ui.info?.let { Notice(it, icon = SivaIcons.Mail) }
            ui.error?.let { Notice(it, danger = true) }
            SButton(when (m) {
                AuthMode.LOGIN -> tr("Кіру", "Войти", "Sign in"); AuthMode.REGISTER -> tr("Код алу", "Получить код", "Get a code")
                AuthMode.CODE -> tr("Растау", "Подтвердить", "Confirm"); AuthMode.RESET -> tr("Код жіберу", "Отправить код", "Send code")
                AuthMode.RESET_CODE -> tr("Құпиясөзді сақтау", "Сохранить пароль", "Save password")
            }, { vm.submit(m, email, password, code) }, Modifier.fillMaxWidth().testTag("submit"), loading = ui.busy)
            if (m == AuthMode.CODE || m == AuthMode.RESET_CODE) SButton(if (ui.resendIn > 0) tr("Қайта жіберу (${ui.resendIn} с)", "Отправить снова (${ui.resendIn} с)", "Resend (${ui.resendIn}s)")
                else tr("Кодты қайта жіберу", "Отправить код снова", "Resend code"), { vm.resend() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, enabled = ui.resendIn == 0 && !ui.busy)
            if (m == AuthMode.LOGIN) LinkButton(tr("Құпиясөзді ұмыттым", "Забыли пароль?", "Forgot password?"), { vm.mode(AuthMode.RESET) })
            Spacer(Modifier.height(8.dp))
            Text(tr("Telegram арқылы тіркелген болсаңыз: сайтта Баптаулар → Аккаунт бөлімінде email қосыңыз, сосын осында сол email-мен кіріңіз.",
                "Если вы входили через Telegram: добавьте email на сайте в Настройки → Аккаунт и войдите здесь с ним.",
                "Signed up with Telegram? Add an email on the website (Settings → Account), then sign in here with it."),
                style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}
