package dev.ysd.genshinplan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ysd.genshinplan.ui.GenshinPlanTheme
import dev.ysd.genshinplan.ui.PlanApp
import dev.ysd.genshinplan.ui.PlanViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 内容自行处理状态栏/导航栏内边距，这里只负责 edge-to-edge 和 ViewModel 注入。
        enableEdgeToEdge()
        setContent {
            GenshinPlanTheme {
                val viewModel: PlanViewModel = viewModel()
                PlanApp(viewModel)
            }
        }
    }
}
