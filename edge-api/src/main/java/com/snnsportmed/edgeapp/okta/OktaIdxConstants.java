package com.snnsportmed.edgeapp.okta;

public final class OktaIdxConstants {

    private OktaIdxConstants() {
    }

    public static final String ION_JSON_MEDIA_TYPE = "application/ion+json; okta-version=1.0.0";

    public static final String HTTPS_PREFIX = "https://";

    public static final String OAUTH2_PATH_PREFIX = "/oauth2/";

    public static final String INTERACT_PATH = "/v1/interact";

    public static final String IDX_BASE_PATH = "/idp/idx";

    public static final String INTROSPECT_PATH = "/introspect";

    public static final String IDENTIFY_PATH = "/identify";

    public static final String CHALLENGE_PATH = "/challenge";

    public static final String CHALLENGE_RESEND_PATH = "/challenge/resend";

    public static final String CHALLENGE_ANSWER_PATH = "/challenge/answer";

    public static final String JSON_AUTHENTICATOR = "authenticator";

    public static final String FORM_CLIENT_ID = "client_id";

    public static final String FORM_SCOPE = "scope";

    public static final String DEFAULT_SCOPE = "openid profile email offline_access";

    public static final String FORM_RESPONSE_TYPE = "response_type";

    public static final String RESPONSE_TYPE_CODE = "code";

    public static final String FORM_REDIRECT_URI = "redirect_uri";

    public static final String FORM_CODE_CHALLENGE_METHOD = "code_challenge_method";

    public static final String PKCE_METHOD_S256 = "S256";

    public static final String FORM_CODE_CHALLENGE = "code_challenge";

    public static final String FORM_STATE = "state";

    public static final String JSON_INTERACTION_HANDLE_RESPONSE = "interaction_handle";

    public static final String JSON_INTERACTION_HANDLE_REQUEST = "interactionHandle";

    public static final String JSON_STATE_HANDLE = "stateHandle";

    public static final String JSON_IDENTIFIER = "identifier";

    public static final String JSON_CREDENTIALS = "credentials";

    public static final String JSON_PASSCODE = "passcode";

    public static final String JSON_REMEDIATION = "remediation";

    public static final String JSON_VALUE = "value";

    public static final String JSON_NAME = "name";

    public static final String JSON_MESSAGES = "messages";

    public static final String JSON_CLASS = "class";

    public static final String MESSAGE_CLASS_ERROR = "ERROR";

    public static final String JSON_I18N = "i18n";

    public static final String JSON_KEY = "key";

    public static final String JSON_MESSAGE = "message";

    public static final String IDX_I18N_KEY_AUTH_FAILURE = "E0000069";

    public static final String REMEDIATION_SELECT_AUTHENTICATOR_AUTHENTICATE = "select-authenticator-authenticate";

    public static final String REMEDIATION_UNLOCK_ACCOUNT = "unlock-account";

    public static final String REMEDIATION_SUCCESS_WITH_INTERACTION_CODE = "successWithInteractionCode";

    /** Present when IDX expects another OTP attempt for the same factor. */
    public static final String REMEDIATION_CHALLENGE_AUTHENTICATOR = "challenge-authenticator";

    public static final String JSON_AUTHENTICATOR_ENROLLMENTS = "authenticatorEnrollments";

    public static final String FIELD_AUTHENTICATOR = "authenticator";

    public static final String JSON_OPTIONS = "options";

    public static final String JSON_LABEL = "label";

    public static final String JSON_RELATES_TO = "relatesTo";

    public static final String JSON_PROFILE = "profile";

    public static final String JSON_EMAIL = "email";

    public static final String JSON_PHONE_NUMBER = "phoneNumber";

    public static final String JSON_PHONE = "phone";

    public static final String JSON_FORM = "form";

    public static final String FIELD_METHOD_TYPE = "methodType";

    public static final String JSON_TYPE = "type";
}
