package org.pacos.config.repository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import static java.net.HttpURLConnection.HTTP_OK;

/**
 * Loads text file from given URL
 */
public final class HttpFileLoader {
    static final int DEFAULT_CONNECT_TIMEOUT_MILLIS = 5_000;
    static final int DEFAULT_READ_TIMEOUT_MILLIS = 10_000;

    private HttpFileLoader() {
    }

    static String getFileContent(URL url) throws IOException {
        return getFileContent((HttpURLConnection) url.openConnection());
    }

    static boolean exists(URL url) throws IOException {
        if (!(url.openConnection() instanceof HttpURLConnection connection)) {
            return false;
        }
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("HEAD");
            connection.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(DEFAULT_READ_TIMEOUT_MILLIS);
            return connection.getResponseCode() == HTTP_OK;
        } finally {
            connection.disconnect();
        }
    }

    static String getFileContent(HttpURLConnection connection) throws IOException {
        try {
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(DEFAULT_READ_TIMEOUT_MILLIS);

            StringBuilder response = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String inputLine;
                while ((inputLine = in.readLine()) != null) {
                    response.append(inputLine);
                }
            }
            return response.toString();
        } finally {
            connection.disconnect();
        }
    }
}
