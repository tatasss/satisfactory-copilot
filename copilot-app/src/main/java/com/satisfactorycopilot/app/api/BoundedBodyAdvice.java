package com.satisfactorycopilot.app.api;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

/**
 * Borne le corps de {@code POST /api/factory-reports} et de {@code POST /api/assistant/messages} (qui porte un rapport) à {@link #MAX_BYTES} (D-121), sans toucher aux autres endpoints.
 * Un {@code Content-Length} trop grand est refusé sans lire le corps ; sans {@code Content-Length} (transfert par
 * morceaux), la lecture s'arrête à un octet de plus que la limite. Le corps accepté est relu depuis la mémoire par le
 * convertisseur JSON. L'exception part dans {@link ApiExceptionHandler} : même ProblemDetail que les autres erreurs.
 */
@ControllerAdvice(assignableTypes = {FactoryReportController.class, AssistantController.class})
class BoundedBodyAdvice extends RequestBodyAdviceAdapter {

    /**
     * 16 Mo : une machine réelle pèse environ 300 octets (inventaires, position), soit 15 Mo pour les 50 000 machines
     * permises ; la limite laisse donc passer un relevé complet.
     */
    static final long MAX_BYTES = 16L * 1024 * 1024;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter, Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        HttpHeaders headers = inputMessage.getHeaders();
        String subject = parameter.getContainingClass() == AssistantController.class ? "La question à l'assistant"
                : "Le relevé d'usine";
        if (headers.getContentLength() > MAX_BYTES) {
            throw new PayloadTooLargeException(MAX_BYTES, subject);
        }
        try (InputStream in = inputMessage.getBody()) {
            byte[] body = in.readNBytes((int) MAX_BYTES + 1);
            if (body.length > MAX_BYTES) {
                throw new PayloadTooLargeException(MAX_BYTES, subject);
            }
            return new HttpInputMessage() {
                @Override
                public InputStream getBody() {
                    return new ByteArrayInputStream(body);
                }

                @Override
                public HttpHeaders getHeaders() {
                    return headers;
                }
            };
        }
    }
}
