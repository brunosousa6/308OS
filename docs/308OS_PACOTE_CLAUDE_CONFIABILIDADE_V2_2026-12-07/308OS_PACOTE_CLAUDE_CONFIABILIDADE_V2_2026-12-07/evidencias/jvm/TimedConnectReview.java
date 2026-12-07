import br.os308.shell.vehicle.TimedConnect;
import java.io.Closeable;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class TimedConnectReview {
  public static void main(String[] args) throws Exception {
    final CountDownLatch actionStarted = new CountDownLatch(1), actionRelease = new CountDownLatch(1);
    final CountDownLatch closeEntered = new CountDownLatch(1), closeRelease = new CountDownLatch(1);
    final AtomicReference<String> closeThread = new AtomicReference<>();
    TimedConnect flight = new TimedConnect();
    ExecutorService ex = Executors.newSingleThreadExecutor(r -> new Thread(r, "collector"));
    Future<?> result = ex.submit(() -> {
      try {
        flight.call(() -> {
          actionStarted.countDown();
          try { actionRelease.await(); } catch (InterruptedException e) { throw new java.io.IOException(e); }
        }, new Closeable() {
          public void close() {
            closeThread.compareAndSet(null, Thread.currentThread().getName());
            closeEntered.countDown();
            try { closeRelease.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
          }
        }, 5000, "conectar");
      } catch (Exception e) { System.out.println("final="+e.getClass().getSimpleName()); }
    });
    try {
      if (!actionStarted.await(2,TimeUnit.SECONDS)) throw new AssertionError("action not started");
      Closeable returnedSocket = flight.armAbort();
      System.out.println("returned_socket="+(returnedSocket!=null));
      if (!closeEntered.await(2,TimeUnit.SECONDS)) throw new AssertionError("close not entered");
      System.out.println("close_thread="+closeThread.get());
      System.out.println("waiter_finished_while_close_blocked="+result.isDone());
      System.out.println("flight_still_single="+flight.isBlocked());
    } finally {
      closeRelease.countDown(); actionRelease.countDown(); result.get(2,TimeUnit.SECONDS); ex.shutdownNow();
    }
  }
}
