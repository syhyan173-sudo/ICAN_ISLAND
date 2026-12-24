package com.icansoft.island

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.icansoft.island.di.AppGraph
import com.icansoft.island.ui.IcanIslandRoot
import com.icansoft.island.ui.theme.IcanIslandTheme

class MainActivity : ComponentActivity() {

    private lateinit var graph: AppGraph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        graph = (application as IcanIslandApp).graph
        setContent {
            IcanIslandTheme {
                IcanIslandRoot(graph)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::graph.isInitialized) graph.refreshPermissions()
    }
}
