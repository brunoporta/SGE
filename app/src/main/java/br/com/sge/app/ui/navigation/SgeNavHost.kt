package br.com.sge.app.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import br.com.sge.app.data.model.ClienteItem
import br.com.sge.app.ui.screens.AgendaScreen
import br.com.sge.app.ui.screens.ClienteCadastroScreen
import br.com.sge.app.ui.screens.ClienteSelecionaScreen
import br.com.sge.app.ui.screens.DigScreen
import br.com.sge.app.ui.screens.HistoricoIncluiScreen
import br.com.sge.app.ui.screens.LoginScreen
import br.com.sge.app.ui.screens.MenuScreen
import br.com.sge.app.ui.viewmodel.AgendaViewModel
import br.com.sge.app.ui.viewmodel.AuthViewModel
import br.com.sge.app.ui.viewmodel.ClientesViewModel
import br.com.sge.app.ui.viewmodel.DigViewModel

object SgeRoutes {
    const val LOGIN = "login"
    const val MENU = "menu"
    const val CLIENTES_SEL = "clientes_sel"
    const val CLIENTE_CAD = "cliente_cad"
    const val HISTORICO_INCLUI = "historico_inclui"
    const val DIG = "dig"
    const val AGENDA = "agenda"
}

@Composable
fun SgeNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    authViewModel: AuthViewModel = viewModel(),
    clientesViewModel: ClientesViewModel = viewModel(),
    digViewModel: DigViewModel = viewModel(),
    agendaViewModel: AgendaViewModel = viewModel()
) {
    val authState by authViewModel.uiState.collectAsState()
    val clientesState by clientesViewModel.uiState.collectAsState()
    val digState by digViewModel.uiState.collectAsState()
    val agendaState by agendaViewModel.uiState.collectAsState()

    NavHost(
        navController = navController,
        startDestination = if (authState.isAuthenticated) SgeRoutes.MENU else SgeRoutes.LOGIN,
        modifier = modifier.fillMaxSize()
    ) {
        composable(SgeRoutes.LOGIN) {
            LoginScreen(
                authViewModel = authViewModel,
                uiState = authState,
                modifier = Modifier.fillMaxSize()
            )
            // Navigate to Menu once authenticated
            if (authState.isAuthenticated) {
                navController.navigate(SgeRoutes.MENU) {
                    popUpTo(SgeRoutes.LOGIN) { inclusive = true }
                }
            }
        }

        composable(SgeRoutes.MENU) {
            MenuScreen(
                codusu = authState.loggedCodUsu,
                onNavigateClientes = {
                    val config = authState.connectionConfig
                    if (config != null) {
                        clientesViewModel.carregarClientes(config, authState.loggedCodUsu)
                    }
                    navController.navigate(SgeRoutes.CLIENTES_SEL)
                },
                onNavigateAgenda = {
                    val config = authState.connectionConfig
                    if (config != null) {
                        agendaViewModel.carregarAdvogados(config, authState.loggedCodUsu)
                    }
                    navController.navigate(SgeRoutes.AGENDA)
                },
                onLogout = {
                    authViewModel.logout()
                    navController.navigate(SgeRoutes.LOGIN) {
                        popUpTo(SgeRoutes.MENU) { inclusive = true }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        composable(SgeRoutes.CLIENTES_SEL) {
            val config = authState.connectionConfig
            if (config != null) {
                ClienteSelecionaScreen(
                    config = config,
                    codusu = authState.loggedCodUsu,
                    viewModel = clientesViewModel,
                    uiState = clientesState,
                    onClienteClick = { cliente ->
                        clientesViewModel.carregarCadastroCliente(config, authState.loggedCodUsu, cliente)
                        navController.navigate(SgeRoutes.CLIENTE_CAD)
                    },
                    onVoltar = {
                        navController.popBackStack()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composable(SgeRoutes.CLIENTE_CAD) {
            val config = authState.connectionConfig
            val cliente = clientesState.selectedCliente
            if (config != null && cliente != null) {
                ClienteCadastroScreen(
                    config = config,
                    codusu = authState.loggedCodUsu,
                    cliente = cliente,
                    viewModel = clientesViewModel,
                    uiState = clientesState,
                    onAcessarDig = {
                        digViewModel.inicializar(config, cliente.nome, cliente.codigo)
                        navController.navigate(SgeRoutes.DIG)
                    },
                    onIncluirHistoricoClick = {
                        navController.navigate(SgeRoutes.HISTORICO_INCLUI)
                    },
                    onVoltar = {
                        navController.popBackStack()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composable(SgeRoutes.HISTORICO_INCLUI) {
            val config = authState.connectionConfig
            val cliente = clientesState.selectedCliente
            if (config != null && cliente != null) {
                HistoricoIncluiScreen(
                    config = config,
                    codusu = authState.loggedCodUsu,
                    cliente = cliente,
                    viewModel = clientesViewModel,
                    uiState = clientesState,
                    onVoltar = {
                        navController.popBackStack()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composable(SgeRoutes.DIG) {
            val config = authState.connectionConfig
            val cliente = clientesState.selectedCliente
            if (config != null && cliente != null) {
                DigScreen(
                    config = config,
                    cliente = cliente,
                    viewModel = digViewModel,
                    uiState = digState,
                    onVoltar = {
                        navController.popBackStack()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        composable(SgeRoutes.AGENDA) {
            val config = authState.connectionConfig
            if (config != null) {
                AgendaScreen(
                    config = config,
                    codusu = authState.loggedCodUsu,
                    viewModel = agendaViewModel,
                    uiState = agendaState,
                    onVoltar = {
                        navController.popBackStack()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
