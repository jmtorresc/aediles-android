package com.jamonete.aediles.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions

/** Búsqueda y cuenta (avatar → ajustes), comunes a las pantallas principales. */
@Composable
fun TopBarActions(session: Session) {
    val actions = LocalActions.current
    IconButton(onClick = actions.openSearch) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
    val settings = stringResource(R.string.settings)
    IconButton(onClick = actions.openSettings, modifier = Modifier.semantics { contentDescription = settings }) {
        val me = session.me
        if (me != null) UserAvatar(me.summary(), size = 30.dp, decorative = true) else Icon(Icons.Outlined.AccountCircle, null)
    }
}
