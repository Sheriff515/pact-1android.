package com.pact.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.pact.app.core.AppCatalog
import com.pact.app.core.AppEntry
import com.pact.app.core.ScheduleEngine
import com.pact.app.core.toSpec
import com.pact.app.data.PactDatabase
import com.pact.app.data.PactPrefs
import com.pact.app.data.ScheduleEntity
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun describeDays(mask: Int): String = when (mask) {
    ScheduleEngine.ALL_DAYS -> "Every day"
    ScheduleEngine.WEEKDAYS -> "Weekdays"
    0b1100000 -> "Weekends"
    else -> DAY_NAMES.indices.filter { mask and (1 shl it) != 0 }.joinToString(" ") { DAY_NAMES[it] }
}

@Composable
fun SchedulesScreen(shell: Shell) {
    val ctx = LocalContext.current
    val db = remember { PactDatabase.get(ctx) }
    val scope = rememberCoroutineScope()
    val schedules by db.schedules().observeAll().collectAsState(initial = emptyList())
    val nowMs by rememberNow(5000)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Focus schedules") {
            SmallButton("Add") { shell.go(Route.ScheduleEdit(0)) }
            Spacer(Modifier.width(8.dp))
        }
        if (schedules.isEmpty()) {
            Column(Modifier.padding(20.dp)) {
                PactCard {
                    Text("Create your first activity", color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "An activity is a time window (daily or on chosen days) when only the apps you allow will open. " +
                            "Everything else is blocked automatically until the window ends.",
                        color = PactColors.Muted, fontSize = 14.sp, lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Add an activity") { shell.go(Route.ScheduleEdit(0)) }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(schedules, key = { it.id }) { s ->
                    val activeNow = s.enabled && ScheduleEngine.isActive(s.toSpec(), LocalDateTime.now())
                    PactCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name, color = PactColors.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("${describeDays(s.daysMask)}  •  ${ScheduleEngine.formatMinute(s.startMinute)} – ${ScheduleEngine.formatMinute(s.endMinute)}",
                                    color = PactColors.Silver, fontSize = 14.sp)
                                val n = s.allowedPackages.split(',').count { it.isNotBlank() }
                                Text("$n allowed app${if (n == 1) "" else "s"}" + if (activeNow) "  •  ACTIVE NOW" else "",
                                    color = if (activeNow) PactColors.Cyan else PactColors.Muted, fontSize = 12.sp)
                            }
                            Switch(
                                checked = s.enabled,
                                onCheckedChange = { want ->
                                    val change = { scope.launch { db.schedules().upsert(s.copy(enabled = want)) }; Unit }
                                    if (!want && activeNow) shell.requireOverride("This activity is active right now.", change) else change()
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = PactColors.Blue)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                if (activeNow) shell.requireOverride("This activity is active right now, so it can't be edited.") { shell.go(Route.ScheduleEdit(s.id)) }
                                else shell.go(Route.ScheduleEdit(s.id))
                            }) { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Edit") }
                            OutlinedButton(onClick = {
                                val del = { scope.launch { db.schedules().delete(s.id) }; Unit }
                                if (activeNow) shell.requireOverride("This activity is active right now, so it can't be deleted.", del) else del()
                            }) { Icon(Icons.Filled.Delete, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Delete") }
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
fun ScheduleEditorScreen(shell: Shell, id: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { PactDatabase.get(ctx) }
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(id == 0L) }
    var name by remember { mutableStateOf("") }
    var mask by remember { mutableIntStateOf(ScheduleEngine.WEEKDAYS) }
    var start by remember { mutableIntStateOf(9 * 60) }
    var end by remember { mutableIntStateOf(12 * 60) }
    var allowed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var enabled by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (id == 0L) {
            allowed = withContext(Dispatchers.IO) { AppCatalog.suggestedEssentials(ctx) }
        } else {
            val s = withContext(Dispatchers.IO) { db.schedules().getAll().firstOrNull { it.id == id } }
            if (s != null) {
                name = s.name; mask = s.daysMask; start = s.startMinute; end = s.endMinute; enabled = s.enabled
                allowed = s.allowedPackages.split(',').filter { it.isNotBlank() }.toSet()
            }
            loaded = true
        }
    }

    if (picking) {
        AppPickerScreen(initial = allowed, onDone = { allowed = it; picking = false })
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader(if (id == 0L) "New activity" else "Edit activity", onClose)
        if (!loaded) return@Column
        OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("Activity name (e.g. Study, Deep work)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), colors = fieldColors())

        SectionTitle("Repeat")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickChip("Daily", mask == ScheduleEngine.ALL_DAYS) { mask = ScheduleEngine.ALL_DAYS }
            QuickChip("Weekdays", mask == ScheduleEngine.WEEKDAYS) { mask = ScheduleEngine.WEEKDAYS }
            QuickChip("Weekends", mask == 0b1100000) { mask = 0b1100000 }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 0..6) {
                val on = mask and (1 shl i) != 0
                Surface(
                    modifier = Modifier.size(40.dp).clickable { mask = mask xor (1 shl i) },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = if (on) PactColors.Blue else PactColors.PanelHigh
                ) { Box(contentAlignment = Alignment.Center) { Text(DAY_LETTERS[i], color = if (on) androidx.compose.ui.graphics.Color.White else PactColors.Muted, fontWeight = FontWeight.Bold) } }
            }
        }
        Text(if (mask == ScheduleEngine.ALL_DAYS) "A daily schedule" else "A weekly schedule: ${describeDays(mask)}",
            color = PactColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        SectionTitle("Time")
        PactCard {
            TimeStepper("Starts", start) { start = it }
            Spacer(Modifier.height(10.dp))
            TimeStepper("Ends", end) { end = it }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    start == end -> "Same start and end time means ALL DAY."
                    start > end -> "Runs overnight into the next day."
                    else -> "Same-day window."
                }, color = PactColors.Muted, fontSize = 12.sp
            )
        }

        SectionTitle("Allowed apps")
        PactCard(onClick = { picking = true }) {
            Text("${allowed.size} app${if (allowed.size == 1) "" else "s"} allowed", color = PactColors.White, fontWeight = FontWeight.Bold)
            Text("Only these apps open during this activity. Phone calls, your keyboard and the home screen always work.",
                color = PactColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(8.dp))
            Text("Tap to choose apps", color = PactColors.Cyan, fontSize = 13.sp)
        }

        Spacer(Modifier.height(20.dp))
        PrimaryButton("Save activity") {
            when {
                name.isBlank() -> shell.snack("Give the activity a name.")
                mask == 0 -> shell.snack("Pick at least one day.")
                else -> scope.launch {
                    db.schedules().upsert(ScheduleEntity(id = id, name = name.trim(), daysMask = mask, startMinute = start,
                        endMinute = end, allowedPackages = allowed.joinToString(","), enabled = enabled))
                    onClose()
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun QuickChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(text) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = PactColors.Blue, selectedLabelColor = androidx.compose.ui.graphics.Color.White,
            labelColor = PactColors.Silver, containerColor = PactColors.PanelHigh)
    )
}

@Composable
private fun TimeStepper(label: String, minute: Int, onChange: (Int) -> Unit) {
    val h = minute / 60
    val m = minute % 60
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = PactColors.Silver, modifier = Modifier.width(60.dp))
        Stepper("%02d".format(h), { onChange(((h + 23) % 24) * 60 + m) }, { onChange(((h + 1) % 24) * 60 + m) })
        Text(" : ", color = PactColors.White, fontSize = 22.sp)
        Stepper("%02d".format(m), { onChange(h * 60 + (m + 55) % 60) }, { onChange(h * 60 + (m + 5) % 60) })
    }
}

@Composable
private fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onMinus, modifier = Modifier.size(36.dp)) { Text("–", fontSize = 18.sp) }
        Text(value, color = PactColors.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FilledTonalIconButton(onClick = onPlus, modifier = Modifier.size(36.dp)) { Text("+", fontSize = 18.sp) }
    }
}

@Composable
fun AppPickerScreen(initial: Set<String>, onDone: (Set<String>) -> Unit) {
    val ctx = LocalContext.current
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<AppEntry>>(emptyList()) { value = withContext(Dispatchers.IO) { AppCatalog.launchableApps(ctx) } }
    val shown = remember(apps, query) { apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Allowed apps (${selected.size})", { onDone(selected) }) {
            TextButton(onClick = { onDone(selected) }) { Text("Done", color = PactColors.Cyan) }
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text("Search apps") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = fieldColors())
        if (apps.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PactColors.Blue) }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(shown, key = { it.pkg }) { app ->
                    val icon = remember(app.pkg) {
                        runCatching { ctx.packageManager.getApplicationIcon(app.pkg).toBitmap(72, 72).asImageBitmap() }.getOrNull()
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = if (app.pkg in selected) selected - app.pkg else selected + app.pkg
                        }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(40.dp))
                        else Spacer(Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, color = PactColors.White, fontSize = 15.sp)
                            Text(app.pkg, color = PactColors.Muted, fontSize = 11.sp)
                        }
                        Checkbox(checked = app.pkg in selected, onCheckedChange = {
                            selected = if (it) selected + app.pkg else selected - app.pkg
                        }, colors = CheckboxDefaults.colors(checkedColor = PactColors.Blue))
                    }
                }
            }
        }
    }
}
