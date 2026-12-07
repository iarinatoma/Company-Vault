package com.example.template.shared.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.example.template.shared.security.RefreshTokenCookieFactory;
import java.lang.reflect.Method;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

@ExtendWith(OutputCaptureExtension.class)
@DisplayName("GlobalExceptionHandler")
class GlobalExceptionHandlerTest {

    private static final String SECRET = "s3cr3t-Canary-42";

    @SuppressWarnings("unchecked")
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(
            new ProblemDetailFactory(mock(ObjectProvider.class)), mock(RefreshTokenCookieFactory.class));

    /** What Jackson reports for {@code {"value": s3cr3t-Canary-42}} — it quotes the body. */
    private static HttpMessageNotReadableException malformedJson() {
        return new HttpMessageNotReadableException(
                "JSON parse error: Unrecognized token '" + SECRET + "': was expecting a JSON value",
                new MockHttpInputMessage(new byte[0]));
    }

    @Test
    @DisplayName("malformed JSON has its own handler instead of the catch-all that logs the message")
    void malformedJson_isNotHandledByTheLoggingCatchAll() {
        Method method = Objects.requireNonNull(
                new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class).resolveMethod(malformedJson()));

        assertThat(method.getName()).isEqualTo("handleUnreadableBody");
    }

    @Test
    @DisplayName("malformed JSON is answered with 400 VALIDATION_FAILED and nothing is logged")
    void malformedJson_isA400AndNotLogged(CapturedOutput output) {
        var response = handler.handleUnreadableBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        var problem = Objects.requireNonNull(response.getBody());
        assertThat(problem.getProperties()).containsEntry("code", "VALIDATION_FAILED");
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("a real unexpected error is still logged, so it can be investigated")
    void unexpectedError_isStillLogged(CapturedOutput output) {
        var response = handler.handleUnexpected(new IllegalStateException("boom"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(output.getAll()).contains("Unhandled exception").contains("boom");
    }
}