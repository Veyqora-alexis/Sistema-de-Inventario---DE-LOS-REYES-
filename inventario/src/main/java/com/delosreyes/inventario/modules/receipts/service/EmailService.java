package com.delosreyes.inventario.modules.receipts.service;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import com.delosreyes.inventario.modules.receipts.dto.ReceiptDtos;

/**
 * EmailService — Envío de boletas en PDF por correo, vía la API HTTP de Resend
 * (https://resend.com). No usa SMTP ni contraseñas de Gmail — solo una API key.
 *
 * CONFIGURACIÓN REQUERIDA (ver application.properties):
 *   resend.api-key              → variable de entorno RESEND_API_KEY (empieza con "re_")
 *   resend.from                 → remitente. "onboarding@resend.dev" mientras no
 *                                  haya un dominio propio verificado en Resend.
 *   app.email.test-mode         → true mientras no haya dominio verificado
 *   app.email.test-recipient    → variable de entorno TEST_EMAIL_RECIPIENT
 *                                  (tu correo verificado en Resend). En modo
 *                                  prueba, TODOS los correos llegan aquí,
 *                                  sin importar el email real del cliente
 *                                  (restricción de Resend en cuentas sin
 *                                  dominio verificado, para evitar spam).
 *
 * SIN INTERNET (app de escritorio offline):
 *   El envío de correos es la ÚNICA función que necesita Internet. Si no hay
 *   API key o no hay conexión, el envío falla en pocos segundos (timeouts de
 *   5 s / 15 s) y se informa al usuario; el resto del sistema no se afecta.
 *
 * CUANDO TENGAS UN DOMINIO PROPIO VERIFICADO EN RESEND:
 *   1. Cambia resend.from a algo como boletas@tudominio.com
 *   2. Cambia app.email.test-mode a false
 *   Y los correos empezarán a llegar directo al cliente real, sin tocar código.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private static final String RESEND_API_URL = "https://api.resend.com/emails";

    private final RestTemplate restTemplate;

    @Value("${resend.api-key}")
    private String apiKey;

    @Value("${resend.from}")
    private String fromAddress;

    @Value("${app.email.test-mode:true}")
    private boolean testMode;

    @Value("${app.email.test-recipient:}")
    private String testRecipient;

    public EmailService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(15_000);
        this.restTemplate = new RestTemplate(factory);
    }

    /** true si hay una API key configurada (no garantiza que haya Internet). */
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public boolean sendReceiptEmail(ReceiptDtos.ReceiptData data, byte[] pdfBytes) {

        String customerEmail = data.getCustomerEmail();

        if (customerEmail == null || customerEmail.isBlank()) {
            log.warn("No se pudo enviar la boleta {}: el cliente no tiene email registrado",
                data.getSaleNumber());
            return false;
        }

        boolean usingTestRecipient = testMode && testRecipient != null && !testRecipient.isBlank();
        String subject = usingTestRecipient
            ? "[PRUEBA - iba para " + customerEmail + "] Boleta " + data.getSaleNumber() + " - De Los Reyes S.A.C"
            : "Boleta de venta " + data.getSaleNumber() + " - De Los Reyes S.A.C";

        return send(customerEmail, subject,
            buildEmailBody(data, usingTestRecipient, customerEmail),
            List.of(buildAttachment(data, pdfBytes)),
            "boleta " + data.getSaleNumber());
    }

    /** Envía el enlace de recuperación de contraseña. */
    public boolean sendPasswordResetEmail(String email, String name, String resetLink) {
        String html = """
            <div style="font-family: Arial, sans-serif; color: #1e293b; max-width: 480px; margin: 0 auto;">
                <h2 style="margin-bottom: 4px;">De Los Reyes ERP</h2>
                <p>Hola %s,</p>
                <p>Recibimos una solicitud para cambiar tu contraseña. El enlace vence en 30 minutos:</p>
                <p><a href="%s">Crear nueva contraseña</a></p>
                <p style="color:#64748b;font-size:13px;">Si no fuiste tú, ignora este correo.</p>
            </div>
            """.formatted(escape(name), resetLink);
        return send(email, "Recuperación de contraseña - De Los Reyes ERP", html, List.of(), "recuperación de contraseña");
    }

    private boolean send(String realRecipient, String subject, String html,
                         List<Map<String, Object>> attachments, String what) {

        if (!isConfigured()) {
            log.warn("Correo de {} NO enviado: no hay RESEND_API_KEY configurada", what);
            return false;
        }

        boolean usingTestRecipient = testMode && testRecipient != null && !testRecipient.isBlank();
        String recipient = usingTestRecipient ? testRecipient : realRecipient;

        try {
            Map<String, Object> body = new HashMap<>();
            body.put("from", fromAddress);
            body.put("to", List.of(recipient));
            body.put("subject", subject);
            body.put("html", html);
            if (!attachments.isEmpty()) {
                body.put("attachments", attachments);
            }

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey);

            var response = restTemplate.postForEntity(RESEND_API_URL, new HttpEntity<>(body, headers), String.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("Correo de {} enviado a {} (destinatario real: {})", what, recipient, realRecipient);
                return true;
            }

            log.error("Resend respondió con estado inesperado {} al enviar {}", response.getStatusCode(), what);
            return false;

        } catch (RestClientException ex) {
            log.error("Error enviando {} a {} vía Resend (¿sin Internet?): {}", what, recipient, ex.getMessage());
            return false;
        }
    }

    private Map<String, Object> buildAttachment(ReceiptDtos.ReceiptData data, byte[] pdfBytes) {
        Map<String, Object> attachment = new HashMap<>();
        attachment.put("filename", "boleta-" + data.getSaleNumber() + ".pdf");
        attachment.put("content", Base64.getEncoder().encodeToString(pdfBytes));
        return attachment;
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private String buildEmailBody(ReceiptDtos.ReceiptData data, boolean isTest, String realCustomerEmail) {
        String testNotice = isTest
            ? "<p style=\"background:#fef3c7;color:#92400e;padding:8px 12px;border-radius:6px;font-size:13px;\">"
              + "Modo prueba: este correo iba dirigido a <strong>" + escape(realCustomerEmail) + "</strong>, "
              + "pero se redirigió aquí porque todavía no hay un dominio verificado en Resend.</p>"
            : "";

        return """
            <div style="font-family: Arial, sans-serif; color: #1e293b; max-width: 480px; margin: 0 auto;">
                %s
                <h2 style="margin-bottom: 4px;">De Los Reyes S.A.C</h2>
                <p style="color: #64748b; margin-top: 0;">Repuestos y accesorios automotrices</p>
                <p>Hola %s,</p>
                <p>Adjuntamos la boleta de tu compra <strong>%s</strong> realizada el %s.</p>
                <p><strong>Total pagado:</strong> S/ %s</p>
                <p>Gracias por tu preferencia.</p>
            </div>
            """.formatted(
                testNotice,
                escape(data.getCustomerName()),
                data.getSaleNumber(),
                data.getSaleDate() != null ? data.getSaleDate().toLocalDate() : "-",
                data.getTotal() != null ? data.getTotal().toPlainString() : "-"
            );
    }
}
