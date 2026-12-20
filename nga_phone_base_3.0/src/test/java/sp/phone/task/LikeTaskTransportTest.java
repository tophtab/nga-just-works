package sp.phone.task;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import sp.phone.vote.PostVoteRepository;

public class LikeTaskTransportTest {
    private static final PostVoteRepository.Key KEY = PostVoteRepository.Key.create("101", 30, 0, true, 0);

    private static final class Store implements PostVoteRepository.Store {
        final Map<String, Integer> values = new HashMap<>();
        int writes;
        @Override public Integer get(String key) { return values.get(key); }
        @Override public void put(String key, int choice) { values.put(key, choice); writes++; }
    }

    private static final class Transport implements LikeTask.Transport {
        final List<Map<String, String>> requests = new ArrayList<>();
        final List<String> cookies = new ArrayList<>();
        final List<LikeTask.Response> callbacks = new ArrayList<>();
        @Override public void post(Map<String, String> parameters, String cookie, LikeTask.Response callback) {
            requests.add(parameters);
            cookies.add(cookie);
            callbacks.add(callback);
        }
    }

    private PostVoteRepository repository(Store store) {
        PostVoteRepository repository = new PostVoteRepository(store);
        repository.setAccount(new PostVoteRepository.Account("101", "fixture-a"));
        return repository;
    }

    @Test public void fixedCookieOverloadRetainsTheExistingMutationWireContract() throws Exception {
        java.lang.reflect.Method method = com.justwen.androidnga.base.network.retrofit.RetrofitServiceKt.class
                .getMethod("postString", Map.class, Map.class, Map.class, kotlin.coroutines.Continuation.class);
        assertEquals("nuke.php", method.getAnnotation(retrofit2.http.POST.class).value());
        assertNotNull(method.getAnnotation(retrofit2.http.FormUrlEncoded.class));
        java.lang.annotation.Annotation[][] annotations = method.getParameterAnnotations();
        assertTrue(hasAnnotation(annotations[0], retrofit2.http.QueryMap.class));
        assertTrue(hasAnnotation(annotations[1], retrofit2.http.HeaderMap.class));
        assertTrue(hasAnnotation(annotations[2], retrofit2.http.FieldMap.class));
    }

    private static boolean hasAnnotation(
            java.lang.annotation.Annotation[] annotations,
            Class<? extends java.lang.annotation.Annotation> target) {
        for (java.lang.annotation.Annotation annotation : annotations) {
            if (annotation.annotationType() == target) return true;
        }
        return false;
    }

    @Test public void realTaskFreezesCookieAndCopiesParametersForEachRequest() {
        Store store = new Store();
        PostVoteRepository repository = repository(store);
        Transport transport = new Transport();
        LikeTask task = new LikeTask(transport, "network_error");
        PostVoteRepository.Request a = repository.begin(KEY, 1);
        repository.setAccount(new PostVoteRepository.Account("202", "fixture-b"));
        task.vote(a, (message, delta, state) -> {});
        PostVoteRepository.Request b = repository.begin(PostVoteRepository.Key.create("202", 31, 42, true, 1), -1);
        task.vote(b, (message, delta, state) -> {});
        assertEquals("fixture-a", transport.cookies.get(0));
        assertEquals("fixture-b", transport.cookies.get(1));
        assertEquals("30", transport.requests.get(0).get("tid"));
        assertEquals("0", transport.requests.get(0).get("pid"));
        assertEquals("1", transport.requests.get(0).get("value"));
        assertEquals("31", transport.requests.get(1).get("tid"));
        assertEquals("42", transport.requests.get(1).get("pid"));
        assertEquals("-1", transport.requests.get(1).get("value"));
        assertEquals("topic_recommend", transport.requests.get(0).get("__lib"));
        assertEquals("add", transport.requests.get(0).get("__act"));
        assertEquals("3", transport.requests.get(0).get("raw"));
        assertEquals("8", transport.requests.get(0).get("__output"));
        try { transport.requests.get(0).put("tid", "9"); fail("request parameters must be immutable"); }
        catch (UnsupportedOperationException expected) { /* captured request cannot be retargeted */ }
    }

    @Test public void failureAndDuplicateTerminalSignalsRollbackAndWriteNothing() {
        Store store = new Store();
        store.values.put(KEY.storageKey(), -1);
        PostVoteRepository repository = repository(store);
        PostVoteRepository.Request request = repository.begin(KEY, 1);
        Transport transport = new Transport();
        AtomicInteger deliveries = new AtomicInteger();
        new LikeTask(transport, "network_error").vote(request, (message, delta, state) -> {
            deliveries.incrementAndGet();
            assertNull(delta);
            assertEquals(-1, state);
            assertFalse(repository.complete(request, delta).success);
        });
        transport.callbacks.get(0).onFailure();
        transport.callbacks.get(0).onSuccess("{\"data\":{\"0\":\"ok\",\"1\":2}}");
        transport.callbacks.get(0).onFailure();
        assertEquals(1, deliveries.get());
        assertEquals(-1, repository.choice(KEY));
        assertEquals(0, store.writes);
    }

    @Test public void successAndDuplicateResponsesDeliverDeltaAndPersistExactlyOnce() {
        Store store = new Store();
        PostVoteRepository repository = repository(store);
        PostVoteRepository.Request request = repository.begin(KEY, 1);
        Transport transport = new Transport();
        AtomicInteger deliveries = new AtomicInteger();
        AtomicInteger score = new AtomicInteger(12);
        new LikeTask(transport, "network_error").vote(request, (message, delta, state) -> {
            deliveries.incrementAndGet();
            assertEquals("ok", message);
            assertEquals(1, state);
            score.addAndGet(repository.complete(request, delta).scoreDelta);
        });
        transport.callbacks.get(0).onSuccess("{\"data\":{\"0\":\"ok\",\"1\":1}}");
        transport.callbacks.get(0).onSuccess("{\"data\":{\"0\":\"ok\",\"1\":1}}");
        transport.callbacks.get(0).onFailure();
        assertEquals(1, deliveries.get());
        assertEquals(13, score.get());
        assertEquals(1, store.writes);
    }

    @Test public void malformedErrorAndWrongDirectionDeltaAreNotSuccessfulWrites() {
        String[] responses = {"", "<html>blocked</html>", "{}", "{\"data\":{\"0\":\"denied\"}}",
                "{\"error\":[\"denied\"],\"data\":{\"0\":\"ok\",\"1\":1}}",
                "{\"data\":{\"0\":\"ok\",\"1\":-2}}", "{\"data\":{\"0\":\"ok\",\"1\":0}}",
                "{\"data\":{\"1\":1}}", "{\"data\":{\"0\":{},\"1\":1}}"};
        for (String response : responses) {
            Store store = new Store();
            PostVoteRepository repository = repository(store);
            PostVoteRepository.Request request = repository.begin(KEY, 1);
            Transport transport = new Transport();
            AtomicInteger deliveries = new AtomicInteger();
            new LikeTask(transport, "network_error").vote(request, (message, delta, state) -> {
                deliveries.incrementAndGet();
                assertNull(delta);
                assertEquals(0, state);
                assertFalse(repository.complete(request, delta).success);
            });
            transport.callbacks.get(0).onSuccess(response);
            assertEquals(1, deliveries.get());
            assertEquals(0, store.writes);
            assertEquals(0, repository.choice(KEY));
        }
    }

    @Test public void lateRealTransportCallbackCannotWriteToNewAccount() {
        Store store = new Store();
        PostVoteRepository repository = repository(store);
        PostVoteRepository.Request request = repository.begin(KEY, 1);
        Transport transport = new Transport();
        AtomicInteger uiUpdates = new AtomicInteger();
        new LikeTask(transport, "network_error").vote(request, (message, delta, state) -> {
            PostVoteRepository.Result result = repository.complete(request, delta);
            if (result != null) uiUpdates.incrementAndGet();
        });
        repository.invalidateAccount(); // Index LiveData fires before activeUser is assigned.
        repository.setAccount(new PostVoteRepository.Account("202", "fixture-b"));
        transport.callbacks.get(0).onSuccess("{\"data\":{\"0\":\"ok\",\"1\":1}}");
        assertEquals(0, uiUpdates.get());
        assertEquals(0, store.writes);
    }

    @Test public void synchronousTransportSetupFailureAlsoCompletesRollback() {
        Store store = new Store();
        PostVoteRepository repository = repository(store);
        PostVoteRepository.Request request = repository.begin(KEY, 1);
        AtomicInteger deliveries = new AtomicInteger();
        new LikeTask((parameters, cookie, callback) -> { throw new IllegalStateException("fixture"); }, "network_error")
                .vote(request, (message, delta, state) -> {
                    deliveries.incrementAndGet();
                    assertNull(delta);
                    assertFalse(repository.complete(request, delta).success);
                });
        assertEquals(1, deliveries.get());
        assertEquals(0, store.writes);
    }
}
