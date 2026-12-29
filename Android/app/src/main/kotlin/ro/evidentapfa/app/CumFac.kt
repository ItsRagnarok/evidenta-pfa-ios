package ro.evidentapfa.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import ro.evidentapfa.core.Subiect

val Subiect.simbol: ImageVector get() = when (id) {
    "inceput" -> Icons.Outlined.Flag
    "lunar" -> Icons.Outlined.EventAvailable
    "factura" -> Icons.Outlined.Description
    "efactura" -> Icons.AutoMirrored.Outlined.Send
    "numerar" -> Icons.Outlined.Payments
    "cheltuieli" -> Icons.Outlined.ShoppingCart
    "mixt" -> Icons.Outlined.DirectionsCar
    "echipament" -> Icons.Outlined.Computer
    "strain" -> Icons.Outlined.Public
    "final" -> Icons.Outlined.Inventory2
    "regim" -> Icons.Outlined.SwapHoriz
    "tva" -> Icons.Outlined.Speed
    "greseala" -> Icons.AutoMirrored.Outlined.Undo
    "inchid" -> Icons.Outlined.PauseCircle
    "control" -> Icons.Outlined.Folder
    else -> Icons.AutoMirrored.Outlined.HelpOutline
}
