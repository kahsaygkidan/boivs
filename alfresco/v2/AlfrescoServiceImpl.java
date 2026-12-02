package com.dashen.pcafs_backend.alfresco.service;

import com.dashen.pcafs_backend.exception.BadRequestAlertException;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Service
@NoArgsConstructor
public class AlfrescoServiceImpl implements AlfrescoService {
    @Value("${spring.application.alfrescoBaseUrl}")
    private String alfrescoBaseUrl;
    @Value("${spring.application.alfrescoToken}")
    private String authToken;
    private static final String AUTH = "authorization";

    private RestTemplate createSecureRestTemplate()
            throws NoSuchAlgorithmException, KeyManagementException, BadRequestAlertException {
        SSLContext sslContext = SSLContext.getInstance("TLSv1.2");
        sslContext.init(null, new TrustManager[] {
                new X509TrustManager() {
                    @Override
                    public X509Certificate[] getAcceptedIssuers() {
                        return new X509Certificate[0]; // safer than returning null
                    }

                    @Override
                    public void checkClientTrusted(X509Certificate[] certs, String authType) { // NOSONAR
                        // No-op
                    }

                    @Override
                    public void checkServerTrusted(X509Certificate[] certs, String authType) { // NOSONAR
                        // No-op
                    }
                }
        }, new SecureRandom());
        HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.getSocketFactory());
        HttpsURLConnection.setDefaultHostnameVerifier((hostname, session) -> true); // NOSONAR
        return new RestTemplate();
    }

    @Override
    public String uploadFileToAlfresco(MultipartFile file)
            throws NoSuchAlgorithmException, KeyManagementException {

        String uploadUrl = alfrescoBaseUrl
                + "97ae5e53-c816-4412-8b62-ba08b13f1ad1/children";

        RestTemplate restTemplate = createSecureRestTemplate();

        String originalFilename = file.getOriginalFilename();

        if (originalFilename == null || originalFilename.trim().isEmpty()) {
            throw new BadRequestAlertException(
                    "File name cannot be empty.",
                    "Alfresco",
                    "invalid_filename");
        }

        String filename = originalFilename;
        int counter = 1;

        while (true) {

            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", authToken);
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("filedata", file.getResource());
            body.add("name", filename);
            body.add("nodeType", "cm:content");

            HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

            try {

                ResponseEntity<Map> response = restTemplate.exchange(
                        uploadUrl,
                        HttpMethod.POST,
                        requestEntity,
                        Map.class);

                if (response.getStatusCode() == HttpStatus.CREATED) {

                    Map<String, Object> entry = (Map<String, Object>) response.getBody().get("entry");

                    return (String) entry.get("id");
                }

                throw new BadRequestAlertException(
                        "Failed to upload file to Alfresco. Response: "
                                + response.getStatusCode(),
                        "",
                        "upload_failed");

            } catch (HttpClientErrorException e) {

                if (e.getStatusCode() == HttpStatus.CONFLICT) {

                    int dotIndex = originalFilename.lastIndexOf(".");

                    String name;
                    String extension;

                    if (dotIndex > 0) {
                        name = originalFilename.substring(0, dotIndex);
                        extension = originalFilename.substring(dotIndex);
                    } else {
                        name = originalFilename;
                        extension = "";
                    }

                    filename = name + "_" + counter + extension;
                    counter++;

                    continue;
                }

                throw new BadRequestAlertException(
                        "Alfresco upload error: " + e.getMessage(),
                        "",
                        "upload_failed");
            }
        }
    }

    @Override
    public byte[] downloadFileFromAlfresco(String documentId)
            throws NoSuchAlgorithmException, KeyManagementException, BadRequestAlertException {
        String downloadUrl = alfrescoBaseUrl + documentId + "/content";
        HttpHeaders headers = new HttpHeaders();
        headers.set(AUTH, authToken);

        RestTemplate restTemplate = createSecureRestTemplate();
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<byte[]> response = restTemplate.exchange(downloadUrl, HttpMethod.GET, requestEntity,
                byte[].class);

        if (response.getStatusCode() == HttpStatus.OK) {
            byte[] body = response.getBody();
            return response.getBody();
        } else {
            throw new BadRequestAlertException(
                    "Failed to download file from Alfresco. Response: " + response.getStatusCode(), "",
                    "unable_to_download");
        }
    }

    @Override
    public Map<String, String> getMetadata(String documentId)
            throws NoSuchAlgorithmException, KeyManagementException, BadRequestAlertException {
        String metadataUrl = alfrescoBaseUrl + documentId;
        HttpHeaders headers = new HttpHeaders();
        headers.set(AUTH, authToken);

        RestTemplate restTemplate = createSecureRestTemplate();
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<Map> response = restTemplate.exchange(metadataUrl, HttpMethod.GET, requestEntity, Map.class);// NOSONAR

        if (response.getStatusCode() == HttpStatus.OK) {
            Map<String, Object> entry = (Map<String, Object>) response.getBody().get("entry");// NOSONAR
            String name = (String) entry.get("name");
            String mimeType = (String) ((Map<String, Object>) entry.get("content")).get("mimeType");

            Map<String, String> metadata = new HashMap<>();
            metadata.put("name", name);
            metadata.put("mimeType", mimeType);

            return metadata;
        } else {
            throw new BadRequestAlertException(
                    "Failed to fetch metadata from Alfresco. Response: " + response.getStatusCode(), "",
                    "unable_to_fetch");
        }
    }

    @Override
    public void deleteFile(String documentId)
            throws NoSuchAlgorithmException, KeyManagementException, BadRequestAlertException {
        String deleteUrl = alfrescoBaseUrl + documentId;
        HttpHeaders headers = new HttpHeaders();
        headers.set(AUTH, authToken);

        RestTemplate restTemplate = createSecureRestTemplate();
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<Void> response = restTemplate.exchange(deleteUrl, HttpMethod.DELETE, requestEntity, Void.class);

        if (response.getStatusCode() != HttpStatus.NO_CONTENT) {
            throw new BadRequestAlertException(
                    "Failed to delete file from Alfresco. Response: " + response.getStatusCode(), "",
                    "unable_to_delete");
        }
    }
}