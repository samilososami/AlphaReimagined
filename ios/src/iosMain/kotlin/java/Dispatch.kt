package kotlinx.coroutines

import java.util.concurrent.ExecutorService

fun ExecutorService.asCoroutineDispatcher(): CloseableCoroutineDispatcher = d
