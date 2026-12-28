package cz.kuba.dash407.nav

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Společná správa stahování trasy: platí vždy jen poslední požadavek. Nový požadavek nebo zrušení
 * předchozí stahování zahodí i s výsledkem, takže se ukončená navigace nemůže sama znovu zapnout.
 */
class Latest(private val scope: CoroutineScope) {
    private var job: Job? = null

    @Synchronized
    fun run(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        job = scope.launch(block = block)
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
    }
}
