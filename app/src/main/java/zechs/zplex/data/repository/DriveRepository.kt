package zechs.zplex.data.repository

import android.content.Context
import android.util.Log
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import zechs.zplex.R
import zechs.zplex.data.model.drive.AuthorizationResponse
import zechs.zplex.data.model.drive.DriveClient
import zechs.zplex.data.model.drive.DriveFile
import zechs.zplex.data.model.drive.DRIVE_READ_SCOPE
import zechs.zplex.data.model.drive.DriveResponse
import zechs.zplex.data.model.drive.File
import zechs.zplex.data.model.drive.FilesResponse
import zechs.zplex.data.model.drive.RefreshTokenRequest
import zechs.zplex.data.model.drive.TokenResponse
import zechs.zplex.data.model.drive.hasScope
import zechs.zplex.data.remote.DriveApi
import zechs.zplex.data.remote.TokenApi
import zechs.zplex.utils.SessionManager
import zechs.zplex.utils.state.Resource
import zechs.zplex.utils.util.DriveApiQueryBuilder
import javax.inject.Inject

class DriveRepository @Inject constructor(
    private val driveApi: DriveApi,
    private val tokenApi: Lazy<TokenApi>,
    private val sessionManager: SessionManager,
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "DriveRepository"
        private val episodePattern = Regex("""S(\d{2})E(\d+)""", RegexOption.IGNORE_CASE)
    }

    suspend fun getSeasonEpisodeFiles(
        showFolderId: String,
        seasonNumber: Int
    ): Map<Int, List<DriveFile>> {
        val folders = getAllFilesInFolder(
            DriveApiQueryBuilder().inParents(showFolderId)
                .mimeTypeEquals("application/vnd.google-apps.folder")
                .trashed(false)
        )
        val seasonFolder = folders.data?.firstOrNull {
            it.name.equals("Season $seasonNumber", ignoreCase = true)
        } ?: return emptyMap()
        val files = getAllFilesInFolder(
            DriveApiQueryBuilder().inParents(seasonFolder.id)
                .mimeTypeNotEquals("application/vnd.google-apps.folder")
                .trashed(false)
        )
        return files.data.orEmpty().map { it.toDriveFile() }
            .filter { it.isVideoFile }
            .mapNotNull { file ->
                val match = episodePattern.find(file.name) ?: return@mapNotNull null
                val episodeNumber = match.groupValues[2].toIntOrNull()
                if (match.groupValues[1].toIntOrNull() == seasonNumber && episodeNumber != null) {
                    episodeNumber to file
                } else null
            }
            .groupBy({ it.first }, { it.second })
    }

    suspend fun getAllFilesInFolder(
        queryBuilder: DriveApiQueryBuilder
    ): Resource<List<File>> {
        try {
            val files = mutableListOf<File>()
            var pageToken: String? = null
            do {
                val response = getFiles(
                    query = queryBuilder.build(),
                    pageToken = pageToken,
                    pageSize = 1000
                )
                when (response) {
                    is Resource.Success -> {
                        files.addAll(response.data?.files.orEmpty())
                        pageToken = response.data?.nextPageToken
                    }
                    is Resource.Error -> return Resource.Error(response.message.orEmpty())
                    is Resource.Loading -> return Resource.Loading()
                }
            } while (pageToken != null)
            return Resource.Success(files)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return doOnError(e)
        }
    }

    suspend fun getFiles(
        query: String,
        pageToken: String?,
        pageSize: Int,
    ): Resource<FilesResponse> {
        val tokenResponse = sessionManager.fetchAccessToken()
            ?: return Resource.Error(context.getString(R.string.access_token_missing))
        return try {
            val files = driveApi.getFiles(
                q = query,
                pageSize = pageSize,
                pageToken = pageToken,
                accessToken = "Bearer ${tokenResponse.accessToken}"
            )
            Resource.Success(files)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            doOnError(e)
        }
    }

    suspend fun getDrives(
        pageToken: String?,
        pageSize: Int,
    ): Resource<DriveResponse> {
        val tokenResponse = sessionManager.fetchAccessToken()
            ?: return Resource.Error(context.getString(R.string.access_token_missing))
        return try {
            val drives = driveApi.getDrives(
                pageSize = pageSize,
                pageToken = pageToken,
                accessToken = "Bearer ${tokenResponse.accessToken}"
            )
            Resource.Success(drives)
        } catch (e: Exception) {
            doOnError(e)
        }
    }

    /**
     *
     * Retrieve access token from datastore.
     *
     * Note: Token is automatically refreshed
     * if it's expired.
     *
     * Note: Everytime token is refreshed it's
     * updated in datastore.
     *
     * @param forceRefresh forcefully refresh the token.
     *
     */
    suspend fun fetchAccessToken(
        client: DriveClient,
        forceRefresh: Boolean = false
    ): Resource<TokenResponse> {
        if (!forceRefresh) {
            val tokenResponse = sessionManager.fetchAccessToken()
            tokenResponse?.let {
                val currentTimeInSeconds = System.currentTimeMillis() / 1000
                if (currentTimeInSeconds >= it.expiresIn) {
                    Log.d(TAG, "Access token has expired. Trying to refresh")
                } else {
                    Log.d(TAG, "Access token is valid")
                    return Resource.Success(data = it)
                }
            }
        } else {
            Log.d(TAG, "Force refreshing access token")
        }

        val refreshToken = sessionManager.fetchRefreshToken()
            ?: return Resource.Error(context.getString(R.string.refresh_token_missing))

        return try {
            val token = tokenApi.get().getAccessToken(
                request = RefreshTokenRequest(
                    clientId = client.clientId,
                    clientSecret = client.clientSecret,
                    refreshToken = refreshToken
                )
            )
            val saved = sessionManager.saveAccessToken(token, refreshToken)
                ?: return Resource.Error(context.getString(R.string.access_token_missing))
            Resource.Success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            doOnError(e)
        }
    }

    /**
     *
     * Exchange authorization code for refresh token.
     *
     * Note: Refresh token and access token both
     * are saved in datastore upon successfully request.
     *
     * @param authorizationCode Auth code received from Sign-in flow.
     *
     */
    suspend fun fetchRefreshToken(
        client: DriveClient,
        authorizationCode: String,
        codeVerifier: String,
        validate: suspend (AuthorizationResponse) -> Int? = { null }
    ): Resource<AuthorizationResponse> {
        return try {
            val token = tokenApi.get().getRefreshToken(
                clientId = client.clientId,
                clientSecret = client.clientSecret,
                redirectUri = client.redirectUri,
                authorizationCode = authorizationCode,
                codeVerifier = codeVerifier
            )
            if (!token.toTokenResponse().hasScope(DRIVE_READ_SCOPE)) {
                return Resource.Error(context.getString(R.string.drive_sign_in_read_permission_required))
            }
            val validationError = validate(token)
            if (validationError != null) return Resource.Error(context.getString(validationError))
            sessionManager.saveDriveSession(client, token)
            Resource.Success(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Resource.Error(context.getString(R.string.drive_sign_in_exchange_failed))
        }
    }

    private inline fun <reified T> doOnError(e: Exception): Resource<T> {
        e.printStackTrace()
        val error = e.message ?: context.getString(R.string.unknown_error_occurred)
        Log.d(TAG, error)
        return Resource.Error(error)
    }

    suspend fun downloadFile(
        fileId: String,
        accessToken: String
    ) = driveApi.downloadFile(fileId, "Bearer $accessToken")

    suspend fun getFile(
        fileId: String,
        accessToken: String
    ) = driveApi.getFile(fileId, "Bearer $accessToken")

}
