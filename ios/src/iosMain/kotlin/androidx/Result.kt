package androidx.activity.result

import androidx.activity.result.contract.ActivityResultContracts

class IntentSenderRequest { class Builder(s: android.content.IntentSender) { fun build() = IntentSenderRequest() } }
class PickVisualMediaRequest(val mediaType: ActivityResultContracts.PickVisualMedia.VisualMediaType)
