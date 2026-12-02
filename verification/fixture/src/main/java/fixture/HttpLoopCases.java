package fixture;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.concurrent.CompletableFuture;

class HttpLoopCases {
    void sequential(HttpClient client, List<HttpRequest> requests) {
        for (var request : requests) {
            client.sendAsync(request, BodyHandlers.discarding()).join(); // expect HttpSendAsyncJoinInLoop
        }
    }

    void poll(HttpClient client, HttpRequest request) {
        while (client.sendAsync(request, BodyHandlers.discarding()).join().statusCode() == 202) { // expect HttpSendAsyncJoinInLoop
            Thread.onSpinWait();
        }
    }

    void sendOnce(HttpClient client, HttpRequest request) {
        client.sendAsync(request, BodyHandlers.discarding()).join();
    }

    void joinStartedRequests(List<CompletableFuture<HttpResponse<Void>>> futures) {
        for (var future : futures) {
            future.join();
        }
    }

    void deferred(HttpClient client, HttpRequest request, List<Runnable> tasks, int count) {
        for (int i = 0; i < count; i++) {
            tasks.add(() -> client.sendAsync(request, BodyHandlers.discarding()).join());
            tasks.add(new Runnable() {
                public void run() {
                    client.sendAsync(request, BodyHandlers.discarding()).join();
                }
            });
        }
    }

    void loopInputs(HttpClient client, HttpRequest request) {
        for (var reply = client.sendAsync(request, BodyHandlers.discarding()).join(); reply.statusCode() != 200; ) {
            break;
        }
        for (var entry : client.sendAsync(request, BodyHandlers.discarding()).join().headers().map().entrySet()) {
            System.out.println(entry.getKey());
        }
    }

    void nestedLoopInputs(HttpClient client, List<HttpRequest> requests) {
        for (var request : requests) {
            for (var reply = client.sendAsync(request, BodyHandlers.discarding()).join(); reply.statusCode() != 200; ) { // expect HttpSendAsyncJoinInLoop
                break;
            }
        }
    }

    HttpResponse<Void> first(HttpClient client, List<HttpRequest> requests) {
        for (var request : requests) {
            return client.sendAsync(request, BodyHandlers.discarding()).join();
        }
        throw new IllegalArgumentException();
    }

    interface OtherClient {
        CompletableFuture<String> sendAsync(HttpRequest request);
    }

    void unrelated(OtherClient client, List<HttpRequest> requests) {
        for (var request : requests) {
            client.sendAsync(request).join();
        }
    }
}
