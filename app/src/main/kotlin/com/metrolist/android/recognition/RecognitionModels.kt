package com.metrolist.android.recognition

data class RecognitionResult(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val coverArtUrl: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val shazamUrl: String? = null,
)

sealed interface RecognitionStatus {
    data object Idle : RecognitionStatus
    data object Listening : RecognitionStatus
    data object Processing : RecognitionStatus
    data class Success(val result: RecognitionResult) : RecognitionStatus
    data class NoMatch(val message: String) : RecognitionStatus
    data class Error(val message: String) : RecognitionStatus
}

class NoRecognitionMatchException(message: String) : IllegalStateException(message)
class RecognitionUserException(message: String) : IllegalStateException(message)
