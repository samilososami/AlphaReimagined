package app.alphareimagined.ui

import androidx.compose.runtime.Composable
import app.alphareimagined.Hub

// Pantallas que en iPhone no tienen de dónde salir. Nada lleva a ellas.
@Composable fun WebcamScreen(hub: Hub, small: Boolean, back: () -> Unit, viaWifi: () -> Unit, float: (() -> Unit)?, show: (String) -> Unit) {}
@Composable fun BlueScreen(hub: Hub, back: () -> Unit, open: (Screen) -> Unit) {}
@Composable fun TidyScreen(hub: Hub, back: () -> Unit, openAside: () -> Unit) {}
@Composable fun AsideScreen(hub: Hub, back: () -> Unit) {}
@Composable fun TidyStrip(aside: Int, size: Long, tidy: () -> Unit, open: () -> Unit) {}
@Composable fun GatherSheet(hub: Hub, close: () -> Unit, show: () -> Unit) {}
