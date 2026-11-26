package com.example.app_recordatorios

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.app_recordatorios.data.OfflineFirstRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import androidx.compose.material.icons.filled.ExitToApp

//  MODELADO DE DATOS

sealed class Priority(val name: String) {
    object Low : Priority("Baja")
    object Medium : Priority("Media")
    object High : Priority("Alta")
}

sealed class ReminderState(val name: String) {
    object Pending : ReminderState("Pendiente")
    object Completed : ReminderState("Completada")
}

data class Category(val name: String)

data class Reminder(
    val id: String,
    val title: String,
    val category: Category,
    val priority: Priority,
    val state: ReminderState,
    val description: String? = null
)


object MockData {
    val categoryColors: Map<Category, Color> = mapOf(
        Category("Trabajo") to Color(0xFF1976D2), // Azul
        Category("Estudio") to Color(0xFF388E3C), // Verde
        Category("Personal") to Color(0xFFF57C00) // Naranja
    )
}


//  REPOSITORIO (simulacion asincronica)

interface ReminderRepository {
    suspend fun getReminders(): Result<List<Reminder>>
    suspend fun getReminder(id: String): Result<Reminder?>
    suspend fun addReminder(reminder: Reminder): Result<Unit>
}

class InMemoryReminderRepository : ReminderRepository {
    // Inicia vacío para poder capturar el "Estado Vacío"
    private val reminders = mutableListOf<Reminder>()

    // Cambiar temporalmente a 'true' para estado de error
    private val simulateError = false

    override suspend fun getReminders(): Result<List<Reminder>> {
        delay(1000)
        if (simulateError) return Result.failure(Exception("Error al conectar con el servidor."))
        return Result.success(reminders.toList())
    }

    override suspend fun getReminder(id: String): Result<Reminder?> {
        delay(500)
        return Result.success(reminders.find { it.id == id })
    }

    override suspend fun addReminder(reminder: Reminder): Result<Unit> {
        delay(1500)
        reminders.add(reminder)
        return Result.success(Unit)
    }
}


//  UISTATES (Estados Tipados Mutuamente Excluyentes)
sealed interface ListUiState {
    object Loading : ListUiState
    object Empty : ListUiState
    data class Success(val reminders: List<Reminder>) : ListUiState
    data class Error(val message: String) : ListUiState
}

data class FormUiState(
    val title: String = "",
    val description: String = "",
    val category: Category? = null,
    val priority: Priority? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val saveError: String? = null
) {
    // Validaciones estrictas
    val titleError: String? get() = if (title.isNotBlank() && title.trim().length < 4) "Mínimo 4 caracteres" else null
    val descriptionError: String? get() = if (description.length > 200) "Máximo 200 caracteres" else null
    val isValid: Boolean get() = title.trim().length >= 4 && description.length <= 200 && category != null && priority != null
}

// VIEWMODEL

class ReminderViewModel(private val repository: OfflineFirstRepository) : ViewModel() {

    // obtenemos los datos reactivos directamente desde eoom a traves del repositorio
    val listState: StateFlow<ListUiState> = repository.getRemindersFlow()
        .map { data ->
            if (data.isEmpty()) ListUiState.Empty else ListUiState.Success(data)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListUiState.Loading)

    private val _formState = MutableStateFlow(FormUiState())
    val formState: StateFlow<FormUiState> = _formState.asStateFlow()

    // metodos del formulario iguales
    fun updateTitle(newTitle: String) { _formState.update { it.copy(title = newTitle) } }
    fun updateDescription(newDesc: String) { _formState.update { it.copy(description = newDesc) } }
    fun selectCategory(cat: Category) { _formState.update { it.copy(category = cat) } }
    fun selectPriority(prio: Priority) { _formState.update { it.copy(priority = prio) } }
    fun resetForm() { _formState.value = FormUiState() }

    fun saveReminder() {
        val current = _formState.value
        if (!current.isValid || current.isSaving) return

        viewModelScope.launch {
            _formState.update { it.copy(isSaving = true) }
            val newReminder = Reminder(
                id = UUID.randomUUID().toString(),
                title = current.title.trim(),
                description = current.description.ifBlank { null },
                category = current.category!!,
                priority = current.priority!!,
                state = ReminderState.Pending
            )
            // se delega al repositorio que lo guardara en room y luego intentara la red
            repository.addReminder(newReminder)
            _formState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    fun toggleEstado(reminder: Reminder) {
        val nuevoEstado = if (reminder.state == ReminderState.Completed) {
            ReminderState.Pending
        } else {
            ReminderState.Completed
        }

        val recordatorioActualizado = reminder.copy(state = nuevoEstado)

        viewModelScope.launch {
            repository.addReminder(recordatorioActualizado)
        }
    }

    fun clearDataOnLogout() {
        viewModelScope.launch {
            repository.clearLocalData()
        }
    }

    fun syncFromCloud() {
        viewModelScope.launch {
            repository.fetchRemindersFromCloud()
        }
    }
}


//  NAVEGACION

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Inicializar la Base de Datos Local (Room)
        val database = androidx.room.Room.databaseBuilder(
            applicationContext,
            com.example.app_recordatorios.data.AppDatabase::class.java, "reminders-db"
        ).build()

        // 2. Inicializar el Cliente de Red (Retrofit)
        val retrofit = retrofit2.Retrofit.Builder()
            .baseUrl("https://jsonplaceholder.typicode.com/")
            .addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create())
            .build()
        val api = retrofit.create(com.example.app_recordatorios.data.ReminderApi::class.java)

        // 3. Crear el Repositorio
        val repository = com.example.app_recordatorios.data.OfflineFirstRepository(database.reminderDao(), api)

        setContent {
            val userPreferences = remember { com.example.app_recordatorios.data.UserPreferences(applicationContext) }
            val appConfig by userPreferences.preferencesFlow.collectAsState(
                initial = com.example.app_recordatorios.data.AppConfig(false, true, "DATE_DESC")
            )
            val coroutineScope = rememberCoroutineScope()

            MaterialTheme(
                colorScheme = if (appConfig.isDarkMode) darkColorScheme() else lightColorScheme()
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {

                    val viewModel: ReminderViewModel = viewModel(
                        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                                return ReminderViewModel(repository) as T
                            }
                        }
                    )

                    AppNavigation(
                        viewModel = viewModel,
                        isDarkMode = appConfig.isDarkMode,
                        onToggleTheme = {
                            coroutineScope.launch { userPreferences.toggleDarkMode(!appConfig.isDarkMode) }
                        },
                        showCompleted = appConfig.showCompleted,
                        onToggleShowCompleted = {
                            coroutineScope.launch { userPreferences.toggleShowCompleted(!appConfig.showCompleted) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppNavigation(
    viewModel: ReminderViewModel,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    showCompleted: Boolean,
    onToggleShowCompleted: () -> Unit
) {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = viewModel()

    // si hay sesion activa arranca en list si no en login
    val startDest = if (authViewModel.isUserLoggedIn()) "list" else "login"

    NavHost(navController = navController, startDestination = startDest) {

        //  PANTALLA DE AUTENTICACION
        composable("login") {
            AuthScreen(
                viewModel = authViewModel,
                onAuthSuccess = {
                    viewModel.syncFromCloud() // descarga los datos de usuario
                    navController.navigate("list") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }

        composable("list") {
            ListScreen(
                viewModel = viewModel,
                isDarkMode = isDarkMode,
                onToggleTheme = onToggleTheme,
                showCompleted = showCompleted,
                onToggleShowCompleted = onToggleShowCompleted,
                onCrearRecordatorio = { navController.navigate("create") },
                onRecordatorioClick = { id -> navController.navigate("detail/$id") },
                onLogout = {
                    viewModel.clearDataOnLogout() // --->  borra los datos locales (Room)
                    authViewModel.logout()        //  cierra sesion (Firebase)
                    navController.navigate("login") {
                        popUpTo(0)
                    }
                }
            )
        }
        composable("create") {
            CreateScreen(viewModel = viewModel, onVolver = { navController.popBackStack() })
        }
        composable(
            route = "detail/{id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getString("id") ?: ""
            DetailScreen(reminderId = id, viewModel = viewModel, onVolver = { navController.popBackStack() })
        }
    }
}
//  PANTALLAS
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    viewModel: ReminderViewModel,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    showCompleted: Boolean,
    onToggleShowCompleted: () -> Unit,
    onCrearRecordatorio: () -> Unit,
    onRecordatorioClick: (String) -> Unit,
    onLogout: () -> Unit
) {
    val uiState by viewModel.listState.collectAsStateWithLifecycle()

    val recordatoriosFiltrados = if (uiState is ListUiState.Success) {
        (uiState as ListUiState.Success).reminders.filter { reminder ->
            showCompleted || reminder.state != ReminderState.Completed
        }
    } else emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mis Recordatorios", fontWeight = FontWeight.Bold) },
                actions = {
                    //  BOTON CERRAR SESIÓN
                    IconButton(onClick = onLogout) {
                        Icon(Icons.Filled.ExitToApp, contentDescription = "Cerrar sesión")
                    }

                    // SWITCH DE MODO OSCURO
                    Text(if (isDarkMode) "🌙" else "☀️", modifier = Modifier.padding(end = 4.dp))
                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = { onToggleTheme() },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = { onToggleShowCompleted() },
                    icon = { Text(if (showCompleted) "🙈" else "👁️") },
                    text = {
                        Text(
                            text = if (showCompleted) "Ocultar Completados" else "Mostrar Completados",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FloatingActionButton(onClick = onCrearRecordatorio) {
                    Icon(Icons.Default.Add, contentDescription = "Crear")
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (val state = uiState) {
                is ListUiState.Loading -> StateComponent(message = "Cargando...", isLoading = true)
                is ListUiState.Empty -> StateComponent(
                    message = "No hay recordatorios.",
                    actionText = "Crear el primero",
                    onAction = onCrearRecordatorio
                )
                is ListUiState.Error -> StateComponent(message = state.message, isError = true)
                is ListUiState.Success -> {
                    if (recordatoriosFiltrados.isEmpty()) {
                        StateComponent(message = "No hay recordatorios para mostrar.")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(recordatoriosFiltrados) { reminder ->
                                ReminderCard(
                                    reminder = reminder,
                                    onClick = { onRecordatorioClick(reminder.id) },
                                    onToggleCompletado = { viewModel.toggleEstado(reminder) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(viewModel: ReminderViewModel, onVolver: () -> Unit) {
    val formState by viewModel.formState.collectAsStateWithLifecycle()

    LaunchedEffect(formState.isSaved) {
        if (formState.isSaved) {
            viewModel.resetForm()
            onVolver()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nuevo Recordatorio") },
                navigationIcon = { IconButton(onClick = onVolver) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver") } }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).padding(16.dp).fillMaxSize()) {
            CustomTextField(
                value = formState.title,
                onValueChange = viewModel::updateTitle,
                label = "Título",
                errorMessage = formState.titleError
            )
            Spacer(modifier = Modifier.height(8.dp))
            CustomTextField(
                value = formState.description,
                onValueChange = viewModel::updateDescription,
                label = "Descripción (Opcional)",
                errorMessage = formState.descriptionError
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text("Categoría:", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Category("Trabajo"), Category("Estudio"), Category("Personal")).forEach { cat ->
                    FilterChip(selected = formState.category == cat, onClick = { viewModel.selectCategory(cat) }, label = { Text(cat.name) })
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Prioridad:", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Priority.Low, Priority.Medium, Priority.High).forEach { prio ->
                    FilterChip(selected = formState.priority == prio, onClick = { viewModel.selectPriority(prio) }, label = { Text(prio.name) })
                }
            }

            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = viewModel::saveReminder,
                enabled = formState.isValid && !formState.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (formState.isSaving) "Guardando..." else "Guardar Recordatorio")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(reminderId: String, viewModel: ReminderViewModel, onVolver: () -> Unit) {
    val listState by viewModel.listState.collectAsStateWithLifecycle()
    val reminder = if (listState is ListUiState.Success) {
        (listState as ListUiState.Success).reminders.find { it.id == reminderId }
    } else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Detalle") },
                navigationIcon = { IconButton(onClick = onVolver) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver") } }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
            if (reminder != null) {
                Text(text = reminder.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Estado: ${reminder.state.name}", color = Color.Gray)
                Text(text = "Categoría: ${reminder.category.name}")
                Text(text = "Prioridad: ${reminder.priority.name}")
                Spacer(modifier = Modifier.height(16.dp))
                if (!reminder.description.isNullOrBlank()) {
                    Text(text = reminder.description, style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                Text("Recordatorio no encontrado.")
            }
        }
    }
}

// COMPONENTES REUTILIZABLES
@Composable
fun ReminderCard( reminder: Reminder, onClick: () -> Unit, modifier: Modifier = Modifier, onToggleCompletado: () -> Unit) {
    val categoryColor = MockData.categoryColors[reminder.category] ?: Color.Gray

    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // CHECKBOX DE ESTADO
            Checkbox(
                checked = reminder.state is ReminderState.Completed, // o == ReminderState.Completed si es un Enum
                onCheckedChange = { onToggleCompletado() },
                modifier = Modifier.padding(start = 8.dp)
            )

            Column(modifier = Modifier
                .weight(1f)
                .padding(top = 16.dp, bottom = 16.dp, end = 16.dp, start = 8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = reminder.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = reminder.state.name,
                        color = if (reminder.state is ReminderState.Completed) Color(0xFF2E7D32) else Color(0xFFD32F2F),
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (reminder.description != null) {
                    Text(text = reminder.description, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(color = categoryColor.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(text = reminder.category.name, color = categoryColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(text = "Prioridad: ${reminder.priority.name}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
@Composable
fun StateComponent(message: String, modifier: Modifier = Modifier, isLoading: Boolean = false, isError: Boolean = false, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (isLoading) CircularProgressIndicator()
        if (isError) Icon(Icons.Default.Warning, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = message, color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified)
        if (actionText != null && onAction != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onAction) { Text(actionText) }
        }
    }
}

@Composable
fun CustomTextField(value: String, onValueChange: (String) -> Unit, label: String, errorMessage: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value, onValueChange = onValueChange, label = { Text(label) },
            isError = errorMessage != null, modifier = Modifier.fillMaxWidth()
        )
        if (errorMessage != null) {
            Text(text = errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
        }
    }
}