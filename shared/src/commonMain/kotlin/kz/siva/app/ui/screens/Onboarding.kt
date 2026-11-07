package kz.siva.app.ui.screens

import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.Lang
import kz.siva.app.core.Prefs
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.logic.StaticData
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

class OnboardingViewModel(val settings: Prefs) : ViewModel() {
    fun setLang(l: Lang) = settings.update { it.copy(lang = l) }
    fun finish(spec: String, course: Int) = settings.update { it.copy(onboarded = true, spec = spec, course = course) }
}

/** the brand: primary square with the cap glyph */
@Composable
fun BrandMark(size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Siva.c.primary), contentAlignment = Alignment.Center) {
        SIcon(SivaIcons.Cap, tint = Siva.c.onPrimary, size = size * 0.6f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = koinViewModel()) {
    val s by vm.settings.state.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(0) }
    var spec by remember { mutableStateOf(s.spec) }
    var course by remember { mutableIntStateOf(s.course) }
    val c = Siva.c
    Column(Modifier.fillMaxSize().background(c.bg).navigationBarsPadding().padding(20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark()
                Spacer(Modifier.width(10.dp))
                Text("SIVA", style = MaterialTheme.typography.headlineSmall, color = c.text)
            }
            if (step == 0) {
                Spacer(Modifier.height(12.dp))
                Text(tr("Студентке керектің бәрі бір жерде", "Всё нужное студенту — в одном месте", "Everything a student needs, in one place"),
                    style = MaterialTheme.typography.displaySmall, color = c.text)
                Text(tr("Сабақ кестесі, мерзімдер, жұмыс, тағылымдама, іс-шаралар мен жеңілдіктер — ҚазАТУ студенттеріне.",
                    "Расписание, дедлайны, работа, стажировки, мероприятия и скидки — для студентов КазАТУ.",
                    "Timetable, deadlines, jobs, internships, events and discounts — for KazATU students."),
                    style = MaterialTheme.typography.bodyLarge, color = c.muted)
                Feature(SivaIcons.Timetable, 0, tr("Бүгінгі сабақтар мен келесі сабақ", "Пары на сегодня и следующая пара", "Today's classes and the next one"))
                Feature(SivaIcons.Briefcase, 2, tr("Қосымша жұмыс пен тағылымдама", "Подработка и стажировки", "Part-time jobs and internships"))
                Feature(SivaIcons.Calendar, 4, tr("Мерзімдер бір күнтізбеде", "Все сроки в одном календаре", "All deadlines in one calendar"))
                Text(tr("Тіл", "Язык", "Language"), style = MaterialTheme.typography.titleMedium, color = c.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Қазақша", s.lang == Lang.KK, { vm.setLang(Lang.KK) })
                    Chip("Русский", s.lang == Lang.RU, { vm.setLang(Lang.RU) })
                    Chip("English", s.lang == Lang.EN, { vm.setLang(Lang.EN) })
                }
            } else {
                Text(tr("Өзіңіз туралы", "О себе", "About you"), style = MaterialTheme.typography.headlineMedium, color = c.text)
                Text(tr("Мамандық пен курс тізімдерді сізге сәйкестендіреді. Міндетті емес, кейін профильде өзгертуге болады. Тек осы құрылғыда сақталады.",
                    "Специальность и курс подстраивают списки под вас. Необязательно, можно изменить в профиле. Хранится только на этом устройстве.",
                    "Your field and year tailor the lists. Optional, editable in Profile later. Stored only on this device."),
                    style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Text(tr("Мамандық", "Специальность", "Field of study"), style = MaterialTheme.typography.titleMedium, color = c.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((id, name) in StaticData.SPECS) Chip(lt(name), spec == id, { spec = if (spec == id) "" else id })
                }
                Text(tr("Курс", "Курс", "Year"), style = MaterialTheme.typography.titleMedium, color = c.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..6) Chip(tr("$n-курс", "$n курс", "Year $n"), course == n, { course = if (course == n) 0 else n })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (step == 0) {
            SButton(tr("Бастау", "Начать", "Get started"), { step = 1 }, Modifier.fillMaxWidth().testTag("onb-next"))
        } else {
            SButton(tr("Дайын", "Готово", "Done"), { vm.finish(spec, course); onDone() }, Modifier.fillMaxWidth().testTag("onb-done"))
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkButton(tr("Артқа", "Назад", "Back"), { step = 0 }, color = c.muted)
                LinkButton(tr("Өткізіп жіберу", "Пропустить", "Skip"), { vm.finish("", 0); onDone() }, Modifier.testTag("onb-skip"))
            }
        }
    }
}

@Composable
private fun Feature(icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        kz.siva.app.ui.components.IconTile(icon, tone, 40.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Siva.c.text)
    }
}

