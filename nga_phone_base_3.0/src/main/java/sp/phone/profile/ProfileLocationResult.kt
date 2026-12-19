package sp.phone.profile

/** No raw response or account material crosses the supplemental read boundary. */
class ProfileLocationResult private constructor(
    @JvmField val kind: Kind,
    @JvmField val location: String?,
    @JvmField val retryAt: Long,
) {
    enum class Kind {
        SUCCESS,
        FAILURE,
        NETWORK_FAILURE,
        RATE_LIMIT,
        SESSION_REJECTED,
    }

    companion object {
        @JvmStatic
        fun success(location: String?): ProfileLocationResult =
            ProfileLocationResult(Kind.SUCCESS, location, 0)

        @JvmStatic
        fun failure(): ProfileLocationResult =
            ProfileLocationResult(Kind.FAILURE, null, 0)

        @JvmStatic
        fun networkFailure(): ProfileLocationResult =
            ProfileLocationResult(Kind.NETWORK_FAILURE, null, 0)

        @JvmStatic
        fun rejected(): ProfileLocationResult =
            ProfileLocationResult(Kind.SESSION_REJECTED, null, 0)

        @JvmStatic
        fun rateLimit(retryAt: Long): ProfileLocationResult =
            ProfileLocationResult(Kind.RATE_LIMIT, null, retryAt)
    }
}
