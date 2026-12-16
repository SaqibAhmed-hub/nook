package com.nook.chat.model

data class ModelSpec(
    val id: String,
    val displayName: String,
    val url: String,
    val fileName: String,
    /** Used for the free-space check and as the progress total until the server reports one. */
    val approxSizeBytes: Long,
    val licenseUrl: String,
)

object ModelCatalog {
    /**
     * Gemma 3n E2B (int4) in LiteRT-LM format: text + image input, ~2B effective
     * parameters. The repository is gated: the user must accept the Gemma license
     * on Hugging Face and download with a read token.
     */
    val GEMMA_3N_E2B = ModelSpec(
        id = "gemma-3n-e2b-it-int4",
        displayName = "Gemma 3n E2B",
        url = "https://huggingface.co/google/gemma-3n-E2B-it-litert-lm/resolve/main/gemma-3n-E2B-it-int4.litertlm",
        fileName = "gemma-3n-E2B-it-int4.litertlm",
        approxSizeBytes = 3_655_827_456L,
        licenseUrl = "https://huggingface.co/google/gemma-3n-E2B-it-litert-lm",
    )

    val default = GEMMA_3N_E2B
}
