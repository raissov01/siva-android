package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

/** «Қызметтер»: campus services. Native screens where built; the rest open the same page on the website. */
@Composable
fun ServicesScreen(nav: NavController) {
    val platform = LocalPlatform.current
    val web = LocalAppEnv.current.prodApi
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Қызметтер", "Сервисы", "Services"), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { RowItem(tr("Кофехана", "Кофейня", "Café"), sub = tr("Алдын ала тапсырыс, кезексіз алу", "Заказ заранее, без очереди", "Order ahead, skip the queue"),
                icon = SivaIcons.Cup, tone = 3, onClick = { nav.navigate(Routes.CAFE) }, modifier = Modifier.testTag("svc-cafe")) }
            item { RowItem(tr("Бағалар мен қатысу", "Оценки и посещаемость", "Grades and attendance"), sub = tr("АБ1, АБ2, емтиханға қанша керек", "РК1, РК2, сколько нужно на экзамене", "RK1, RK2, what you need on the exam"),
                icon = SivaIcons.Grades, tone = 2, onClick = { nav.navigate(Routes.GRADES) }, modifier = Modifier.testTag("svc-grades")) }
            item { RowItem(tr("Менің өтінімдерім", "Мои заявки", "My applications"), icon = SivaIcons.Briefcase, tone = 0, onClick = { nav.navigate(Routes.APPS) }, modifier = Modifier.testTag("svc-apps")) }
            item { RowItem(tr("Полиграфия", "Полиграфия", "Print shop"), sub = tr("Файл жүктеп, басып шығаруға тапсырыс", "Загрузите файл и закажите печать", "Upload a file and order printing"),
                icon = SivaIcons.Printer, tone = 1, onClick = { nav.navigate(Routes.PRINT) }, modifier = Modifier.testTag("svc-print")) }
            item { RowItem(tr("Клубтар", "Клубы", "Clubs"), icon = SivaIcons.Users, tone = 4, onClick = { nav.navigate(Routes.CLUBS) }, modifier = Modifier.testTag("svc-clubs")) }
            item { RowItem(tr("Кампус картасы", "Карта кампуса", "Campus map"), icon = SivaIcons.Map, tone = 2, onClick = { nav.navigate(Routes.MAP) }, modifier = Modifier.testTag("svc-map")) }
            item { RowItem(tr("Жоғалған заттар", "Бюро находок", "Lost & found"), icon = SivaIcons.Lostfound, tone = 0, onClick = { platform.openUrl("$web/lostfound") }) }
            item { RowItem(tr("Сұрақ-жауап", "Вопросы и ответы", "Q&A"), icon = SivaIcons.Qa, tone = 4, onClick = { platform.openUrl("$web/qa") }) }
            item { Text(tr("Белгісі жоқтары әзірге сайтта ашылады.", "Остальные пока открываются на сайте.", "The others open on the website for now."),
                style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
        }
    }
}
