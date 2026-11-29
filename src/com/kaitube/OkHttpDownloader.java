package com.kaitube;

import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.Dns;
import okhttp3.OkHttpClient;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;

/**
 * Clean stateless OkHttp Downloader adapter for NewPipeExtractor (no CookieJar pollution).
 * Uses IPv4-first DNS (eliminates 5G+/VoNR IPv6 stalls on Indian carriers) and high-concurrency pool.
 */
public final class OkHttpDownloader extends Downloader {

    public static final String MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36";
    public static final String CONSENT_COOKIE =
            "CONSENT=YES+cb.20210328-17-p0.en+FX+456; SOCS=CAISNQgDEitib3FfaWRlbnRpdHlmcm9udGVuZHVpc2VydmVyXzIwMjMwNjE4LjA2X3AwGgJlbiACGgYIgLCspAY";

    private final OkHttpClient client;

    public OkHttpDownloader() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(128);
        dispatcher.setMaxRequestsPerHost(40);

        this.client = new OkHttpClient.Builder()
                .connectionPool(new ConnectionPool(24, 5, TimeUnit.MINUTES))
                .dispatcher(dispatcher)
                .dns(new IPv4FirstDns())
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .build();
    }

    public OkHttpClient getClient() {
        return client;
    }

    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        String httpMethod = request.httpMethod();
        String url = request.url();
        Map<String, List<String>> headers = request.headers();
        byte[] dataToSend = request.dataToSend();

        RequestBody body = null;
        if (dataToSend != null) {
            body = RequestBody.create(dataToSend);
        }

        okhttp3.Request.Builder builder = new okhttp3.Request.Builder()
                .method(httpMethod, body)
                .url(url)
                .addHeader("User-Agent", MOBILE_USER_AGENT)
                .addHeader("Accept-Language", "en-US,en;q=0.9");

        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            String key = entry.getKey();
            List<String> values = entry.getValue();
            builder.removeHeader(key);
            for (String v : values) {
                builder.addHeader(key, v);
            }
        }

        okhttp3.Request builtReq = builder.build();
        okhttp3.Response response = null;
        IOException lastIo = null;
        for (int attempt = 0; attempt <= 2; attempt++) {
            try {
                okhttp3.Response r = client.newCall(builtReq).execute();
                if ((r.code() == 403 || r.code() == 429) && attempt < 2) {
                    r.close();
                    try { Thread.sleep(250L * (attempt + 1)); } catch (InterruptedException ignored) {}
                    continue;
                }
                response = r;
                break;
            } catch (IOException ioe) {
                lastIo = ioe;
                if (attempt < 2) {
                    try { Thread.sleep(250L * (attempt + 1)); } catch (InterruptedException ignored) {}
                }
            }
        }
        if (response == null) {
            throw lastIo != null ? lastIo : new IOException("Request failed");
        }
        if (response.code() == 429) {
            response.close();
            throw new ReCaptchaException("reCaptcha Challenge requested", url);
        }

        ResponseBody respBody = response.body();
        String bodyStr = respBody != null ? respBody.string() : "";
        String latestUrl = response.request().url().toString();
        return new Response(
                response.code(),
                response.message(),
                response.headers().toMultimap(),
                bodyStr,
                latestUrl
        );
    }

    /**
     * Prefers IPv4 addresses over IPv6 to eliminate broken IPv6 routing / 5G+ VoNR handshake stalls,
     * falling back to all system addresses when no IPv4 record exists.
     */
    private static final class IPv4FirstDns implements Dns {
        @Override
        public List<InetAddress> lookup(String hostname) throws UnknownHostException {
            List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
            List<InetAddress> ipv4 = new ArrayList<>();
            for (InetAddress addr : all) {
                if (addr instanceof Inet4Address) {
                    ipv4.add(addr);
                }
            }
            return ipv4.isEmpty() ? all : ipv4;
        }
    }
}
