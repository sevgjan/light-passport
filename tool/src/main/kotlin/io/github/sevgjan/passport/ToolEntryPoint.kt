package io.github.sevgjan.passport

import com.thelightphone.sdk.EntryPoint
import com.thelightphone.sdk.LightEntryPoint
import com.thelightphone.toolmanager.ClientLeafNode
import com.thelightphone.toolmanager.ClientToolManifest
import com.thelightphone.toolmanager.FileBrowserSpec

/** Tells the Tool Manager what to show for this tool in the browser. */
@EntryPoint
object ToolEntryPoint : LightEntryPoint {
    override fun getToolManagerManifest() = ClientToolManifest(
        title = "Passport",
        roots = listOf(
            ClientLeafNode(
                FileBrowserSpec(
                    label = "Pages",
                    path = "passport",
                    headerText = "Each page you export is saved here as a PNG.",
                ),
            ),
        ),
    )
}
