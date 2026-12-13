import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import com.justwen.androidnga.base.network.retrofit.RetrofitService;
import gov.anzong.androidnga.http.OnHttpCallBack;
import io.reactivex.Observable;
import io.reactivex.plugins.RxJavaPlugins;
import io.reactivex.schedulers.Schedulers;
import io.reactivex.subjects.PublishSubject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import sp.phone.mvp.model.TopicListModel;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.presenter.TopicListPresenter;
import sp.phone.ui.adapter.BaseAppendableAdapter;
import sp.phone.param.TopicListParam;

/** Real Rx pipeline and converter, controlled zero-socket HTTP responses. */
public final class HotTopicBoundaryProbe {
    public static void main(String[] args) throws Exception {
        RxJavaPlugins.setIoSchedulerHandler(ignored -> Schedulers.trampoline());
        try {
            switch (args[0]) {
                case "model_atomic_success": modelAtomicSuccess(); break;
                case "refresh_replaces": refreshReplaces(); break;
                case "rank": rank(); break;
                case "paging": paging(); break;
                case "recreate": recreate(); break;
                case "atomic_error": atomicError(); break;
                case "remove_offline": removeOffline(); break;
                default: throw new AssertionError("Unknown scenario " + args[0]);
            }
            System.out.println("PASS " + args[0]);
        } finally {
            RxJavaPlugins.reset();
        }
    }

    private static void modelAtomicSuccess() {
        Service service = new Service();
        RetrofitHelper.service = service;
        List<TopicListInfo> successes = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        TopicListParam param = hotParam(7);
        new TopicListModel().loadTwentyFourList(param, sink(successes, errors), 5);
        service.send(1, wire(1, 1000));
        check(successes.isEmpty(), "An unfinished five-page fetch must not publish partial success: " + successes.size());
        for (int page=2; page<=5; page++) {
            service.send(page, wire(page, 1000+page));
            if (page<5) check(successes.isEmpty(), "No success before all pages complete");
        }
        check(errors.isEmpty(), "No errors on valid pages: " + errors);
        check(successes.size()==1, "Exactly one complete success: " + successes.size());
        check(successes.get(0).getThreadPageList().size()==5, "All five pages must be combined");
        check(successes.get(0).curTime==1005, "Use one current server timestamp for the batch");
    }

    private static void refreshReplaces() {
        Flow flow = new Flow();
        flow.presenter.loadPage(1, flow.param);
        flow.model.success(0, topics(1, 20));
        check(flow.first.size()==1, "A complete hot ranking must publish a replacement, not wait for five callbacks");
        check(flow.next.isEmpty(), "Initial hot ranking must never use the append channel");
        check(flow.rows.getItemCount()==20, "First ranking has twenty rows");
        flow.presenter.loadPage(1, flow.param);
        check(flow.rows.getItemCount()==20, "Keep current content during refresh");
        flow.model.success(1, topics(101, 20));
        check(flow.first.size()==2, "Successful refresh replaces once");
        check(flow.rows.getItemCount()==20, "Refresh must not append to the previous ranking");
        check(flow.rows.getItem(0).getTid()==101, "New ranking replaces old row identities");
        check(flow.first.get(0).getThreadPageList().get(0).getTid()==1, "An emitted batch cannot be mutated by a later refresh");
    }

    private static void removeOffline() {
        Service service = new Service();
        RetrofitHelper.service = service;
        List<String> errors = new ArrayList<>();
        new TopicListModel().removeTopic(topics(9, 1).getThreadPageList().get(0), new OnHttpCallBack<String>() {
            public void onSuccess(String value) { throw new AssertionError("offline deletion succeeded"); }
            public void onError(String message) { errors.add(message); }
        });
        check(errors.size() == 1 && errors.get(0) != null && !errors.get(0).isBlank(),
                "offline removal must deliver exactly one nonempty failure, got " + errors);
    }

    private static void atomicError() {
        Service service = new Service();
        RetrofitHelper.service = service;
        List<TopicListInfo> successes = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        new TopicListModel().loadTwentyFourList(hotParam(7), sink(successes, errors), 5);
        service.send(1, wire(1, 1000));
        service.pages.get(2).onError(new java.io.IOException("offline"));
        check(successes.isEmpty() && errors.size()==1, "failing a later page must not publish a partial ranking");
    }

    private static void recreate() {
        Flow f = new Flow();
        f.param.twentyfour = 0;
        f.presenter.loadPage(1, f.param);
        f.model.success(0, topics(1,20));
        for (int page=2; page<=3; page++) {
            f.presenter.loadNextPage(page, f.param);
            f.model.success(page-1, topics(1+(page-1)*20,20));
        }
        Rows rebuilt = new Rows();
        f.presenter.getFirstTopicList().observeForever(info -> {
            if (info!=null) { rebuilt.clear(); rebuilt.appendData(info.getThreadPageList()); }
        });
        f.presenter.getNextTopicList().observeForever(info -> {
            if (info!=null) f.presenter.replayFrom(rebuilt.getNextPage(), page -> rebuilt.appendData(page.getThreadPageList()));
        });
        check(rebuilt.getItemCount()==60, "must restore the middle page: " + rebuilt.getItemCount());
        for(int i=0; i<60; i++) check(rebuilt.getItem(i).getTid()==i+1, "preserve row order");
        check(rebuilt.getNextPage()==4, "preserve next cursor");
        f.presenter.loadNextPage(rebuilt.getNextPage(), f.param);
        f.presenter.loadNextPage(rebuilt.getNextPage(), f.param);
        check(f.model.pages.equals(List.of(1, 2, 3, 4)), "resume at 4 exactly once");
        f.model.success(3, topics(61, 20));
        check(rebuilt.getItemCount()==80 && rebuilt.getNextPage()==5, "do not duplicate a single live delta");
    }

    private static void paging() {
        Flow f = new Flow();
        f.param.twentyfour=0;
        f.presenter.loadPage(1, f.param);
        f.presenter.loadPage(1, f.param);
        f.model.success(0, topics(1, 20));
        f.presenter.loadNextPage(2, f.param);
        f.model.calls.get(1).onError("offline");
        f.presenter.loadNextPage(2, f.param);
        check(f.model.calls.size()==2, "failed page requires manual retry");
        f.presenter.retryFailedPage();
        f.presenter.retryFailedPage();
        check(f.model.pages.equals(List.of(1,2,2)) && f.presenter.isAppending(), "retry the failed cursor only once");
        f.model.calls.get(1).onError("late");
        check(f.presenter.isPageLoading() && f.presenter.getFailedPage()==0, "stale failure must not settle retry");
        f.model.success(2, topics(21,20));
        check(f.rows.getItemCount()==40 && !f.presenter.isPageLoading(), "retry preserves earlier rows");
        f.presenter.loadPage(1, f.param);
        f.model.success(3, topics(101, 20));
        f.model.success(0, topics(301, 20));
        check(f.rows.getItem(0).getTid()==101, "late first receipt ignored");
    }

    private static void rank() {
        Flow f = new Flow();
        f.presenter.loadPage(1, f.param);
        TopicListInfo batch = topics(1, 60);
        batch.getThreadPageList().get(59).setReplies(999);
        batch.getThreadPageList().get(0).setPostDate(batch.curTime - 86401);
        batch.getThreadPageList().get(2).setTid(2);
        f.model.success(0, batch);
        check(f.rows.getItemCount() == 20 && f.rows.getItem(0).getTid() == 60, "sort the full ranking before truncating");
        f.presenter.loadNextPage(2, f.param);
        f.presenter.loadNextPage(3, f.param);
        f.presenter.loadNextPage(4, f.param);
        check(f.first.get(0).hasMoreHotTopics() && f.next.get(0).hasMoreHotTopics()
                && !f.next.get(1).hasMoreHotTopics(), "disable paging on the last receipt");
        check(f.next.size() == 2 && f.next.get(0).getThreadPageList().size() == 20 &&
                f.next.get(1).getThreadPageList().size() == 10, "emit the additional 20 and 10 once");
        check(f.rows.getItemCount() == 50 && f.rows.getItem(1).getTid() == 2 && f.rows.getItem(2).getTid() == 4,
                "exclude expired entries and deduplicate before capping");
        f.presenter.loadPage(1, f.param);
        f.model.calls.get(1).onError("offline");
        check(f.rows.getItemCount() == 50, "failed refresh must retain the published ranking");
        f.presenter.loadPage(1, f.param);
        f.model.success(2, topics(200, 2));
        f.model.success(1, topics(300, 20));
        check(f.rows.getItemCount() == 2 && f.rows.getItem(0).getTid() == 200, "old requests must not replace the new ranking");
    }

    private static TopicListInfo topics(int start,int count) {
        TopicListInfo info=new TopicListInfo(); info.curTime=1_700_000_000;
        for(int i=0;i<count;i++) {
            ThreadPageInfo row=new ThreadPageInfo(); row.setTid(start+i);
            row.setPostDate(info.curTime-100); row.setReplies(count-i); info.addThreadPage(row);
        }
        return info;
    }

    private static TopicListParam hotParam(int fid) {
        TopicListParam param = new TopicListParam(); param.twentyfour=1; param.fid=fid; return param;
    }

    private static OnHttpCallBack<TopicListInfo> sink(List<TopicListInfo> successes, List<String> errors) {
        return new OnHttpCallBack<TopicListInfo>() {
            public void onSuccess(TopicListInfo info) { successes.add(info); }
            public void onError(String message) { errors.add(message); }
        };
    }

    private static String wire(int tid,int time) {
        return "{\"time\":"+time+",\"data\":{\"__F\":{\"fid\":7,\"name\":\"fixture\",\"sub_forums\":\"\"},\"__T\":{\"0\":{\"tid\":"+tid+",\"author\":\"fixture\",\"authorid\":\"42\",\"subject\":\"topic\",\"postdate\":1000,\"replies\":10}}}}";
    }

    private static void check(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class RecordingModel extends TopicListModel {
        final List<Integer> pages = new ArrayList<>();
        final List<OnHttpCallBack<TopicListInfo>> calls=new ArrayList<>();
        @Override public void loadTopicList(int page, TopicListParam param, OnHttpCallBack<TopicListInfo> callback) {
            pages.add(page); calls.add(callback);
        }
        @Override public void loadTwentyFourList(TopicListParam param,OnHttpCallBack<TopicListInfo> callback,int count) {
            check(count==5,"Preserve the five-page fetch budget"); calls.add(callback);
        }
        void success(int call,TopicListInfo info) { calls.get(call).onSuccess(info); }
    }

    private static final class Presenter extends TopicListPresenter {
        static RecordingModel model;
        @Override protected TopicListModel onCreateModel() { return model; }
    }

    private static final class Rows extends BaseAppendableAdapter<ThreadPageInfo,androidx.recyclerview.widget.RecyclerView.ViewHolder> {
        Rows() { super(null); }
    }

    private static final class Flow {
        final RecordingModel model;
        final Presenter presenter;
        final TopicListParam param=hotParam(7);
        final Rows rows=new Rows();
        final List<TopicListInfo> first=new ArrayList<>(),next=new ArrayList<>();
        Flow() {
            RetrofitHelper.service=new Service(); model=new RecordingModel(); Presenter.model=model;
            presenter=new Presenter(); presenter.setRequestParam(param);
            presenter.getFirstTopicList().observeForever(info -> {
                if(info!=null) { first.add(info); rows.clear(); rows.appendData(info.getThreadPageList()); }
            });
            presenter.getNextTopicList().observeForever(info -> {
                if(info!=null) { next.add(info); rows.appendData(info.getThreadPageList()); }
            });
        }
    }

    private static final class Service implements RetrofitService {
        final Map<Integer,PublishSubject<String>> pages = new LinkedHashMap<>();
        @Override public Observable<String> get(String url) {
            int page = Integer.parseInt(url.substring(url.indexOf("page=")+5).split("&")[0]);
            PublishSubject<String> source = PublishSubject.create(); pages.put(page,source); return source;
        }
        @Override public Observable<String> post(Map<String,String> fields) { return Observable.error(new java.io.IOException("offline fixture")); }
        void send(int page,String response) { PublishSubject<String> source=pages.get(page); source.onNext(response); source.onComplete(); }
    }
}
