package com.amolieres.setlistync.feature.user.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import com.amolieres.setlistync.app.designsystem.AppDimens
import com.amolieres.setlistync.app.designsystem.components.AppCenteredLoader
import com.amolieres.setlistync.feature.user.presentation.UserAuthEvent
import com.amolieres.setlistync.feature.user.presentation.UserAuthUiEvent
import com.amolieres.setlistync.feature.user.presentation.UserAuthUiState
import setlistsync.composeapp.generated.resources.Res
import setlistsync.composeapp.generated.resources.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun UserAuthScreen(
    uiState: UserAuthUiState,
    eventFlow: Flow<UserAuthEvent>,
    onNavigateToMain: () -> Unit,
    onScreenEvent: (UserAuthUiEvent) -> Unit,
) {

    LaunchedEffect(eventFlow) {
        eventFlow.collect { event ->
            when (event) {
                is UserAuthEvent.OnSubmitSuccess -> onNavigateToMain()
            }
        }
    }

    if (uiState.isCheckingSession) {
        AppCenteredLoader()
        return
    }

    val focusManager = LocalFocusManager.current

    // The ViewModel never rewrites the password, so a one-way sync is enough.
    val passwordState = rememberTextFieldState(uiState.password)
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text.toString() }
            .collect { onScreenEvent(UserAuthUiEvent.PasswordChanged(it)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { focusManager.clearFocus() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(AppDimens.SpacingXl),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        Text(
            text = if (uiState.isLoginMode) stringResource(Res.string.auth_title_login) else stringResource(Res.string.auth_title_create_account),
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(AppDimens.SpacingL))

        AnimatedVisibility(!uiState.isLoginMode) {
            OutlinedTextField(
                value = uiState.firstName,
                onValueChange = { onScreenEvent(UserAuthUiEvent.FirstNameChanged(it)) },
                label = { Text(stringResource(Res.string.auth_label_first_name)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(AppDimens.SpacingS))
        }
        AnimatedVisibility(!uiState.isLoginMode) {
            OutlinedTextField(
                value = uiState.lastName,
                onValueChange = { onScreenEvent(UserAuthUiEvent.LastNameChanged(it)) },
                label = { Text(stringResource(Res.string.auth_label_last_name)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(AppDimens.SpacingS))
        }

        OutlinedTextField(
            value = uiState.email,
            onValueChange = { onScreenEvent(UserAuthUiEvent.EmailChanged(it)) },
            label = { Text(stringResource(Res.string.auth_label_email)) },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(AppDimens.SpacingS))

        OutlinedSecureTextField(
            state = passwordState,
            label = { Text(stringResource(Res.string.auth_label_password)) },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(AppDimens.SpacingL))

        Button(
            onClick = { onScreenEvent(UserAuthUiEvent.Submit) },
            modifier = Modifier.fillMaxWidth(),
            enabled = uiState.isFormValid
        ) {
            Text(if (uiState.isLoginMode) stringResource(Res.string.auth_title_login) else stringResource(Res.string.auth_title_create_account))
        }

        Spacer(Modifier.height(AppDimens.SpacingS))

        TextButton(onClick = { onScreenEvent(UserAuthUiEvent.ToggleMode) }) {
            Text(
                if (uiState.isLoginMode)
                    stringResource(Res.string.auth_switch_to_create)
                else
                    stringResource(Res.string.auth_switch_to_login)
            )
        }

        if (uiState.isLoading) {
            Spacer(Modifier.height(AppDimens.SpacingM))
            CircularProgressIndicator()
        }

        uiState.error?.let {
            Spacer(Modifier.height(AppDimens.SpacingM))
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }
        } // Column
    } // Box
}

@Preview(showBackground = true)
@Composable
fun UserAuthScreenPreview() {
    UserAuthScreen(UserAuthUiState(), onScreenEvent = {}, onNavigateToMain = {}, eventFlow = emptyFlow())
}
