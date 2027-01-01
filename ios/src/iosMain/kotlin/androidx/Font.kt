package androidx.compose.ui.text.font

fun Font(id: Int, weight: FontWeight = FontWeight.Normal, style: FontStyle = FontStyle.Normal): Font = androidx.compose.ui.text.platform.Font("r$id", androidx.compose.ui.res.bytes(id), weight, style)
