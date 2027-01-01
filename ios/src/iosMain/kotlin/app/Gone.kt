package app.alphareimagined.ui

import androidx.compose.runtime.Composable
import app.alphareimagined.Hub

// Pantallas que en iPhone no tienen de dónde salir. Nada lleva a ellas.
@Composable fun WebcamScreen(hub: Hub, small: Boolean, back: () -> Unit, viaWifi: () -> Unit, float: (() -> Unit)?, show: (String) -> Unit) {}
@Composable fun GatherSheet(hub: Hub, close: () -> Unit, show: () -> Unit) {}
