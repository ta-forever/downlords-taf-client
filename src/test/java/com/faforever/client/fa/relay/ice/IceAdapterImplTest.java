package com.faforever.client.fa.relay.ice;

import com.faforever.client.config.ClientProperties;
import com.faforever.client.fa.relay.ice.event.IceAdapterStateChanged;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.FafService;
import com.google.common.eventbus.EventBus;
import com.nbarraille.jjsonrpc.JJsonPeer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@RunWith(MockitoJUnitRunner.class)
public class IceAdapterImplTest {

  @Mock
  private ApplicationContext applicationContext;
  @Mock
  private ClientProperties clientProperties;
  @Mock
  private PlayerService playerService;
  @Mock
  private EventBus eventBus;
  @Mock
  private FafService fafService;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private JJsonPeer peer;

  private IceAdapterImpl instance;
  private Process adapter;

  /** Stands in for an adapter: hangs for a minute, or exits with 0 after the given number of milliseconds. */
  public static class FakeAdapter {
    public static void main(String[] args) throws Exception {
      Thread.sleep(args.length > 0 ? Long.parseLong(args[0]) : 60_000);
    }
  }

  @Before
  public void setUp() {
    instance = new IceAdapterImpl(applicationContext, clientProperties, playerService, eventBus, fafService, preferencesService);
  }

  @After
  public void tearDown() {
    if (adapter != null) {
      adapter.destroyForcibly();
    }
  }

  private Process startFakeAdapter(String... args) throws Exception {
    String classes = Paths.get(FakeAdapter.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    ProcessBuilder builder = new ProcessBuilder(
        Paths.get(System.getProperty("java.home"), "bin", "java").toString(), "-cp", classes, FakeAdapter.class.getName());
    builder.command().addAll(java.util.List.of(args));
    adapter = builder.start();
    return adapter;
  }

  @Test
  public void hangingAdapterIsKilledAfterStop() throws Exception {
    ReflectionTestUtils.setField(instance, "process", startFakeAdapter());
    ReflectionTestUtils.setField(instance, "peer", peer);

    instance.stop();

    verify(peer).sendAsyncRequest(eq("quit"), any(), any(), anyBoolean());
    assertFalse("must get time to exit by itself", adapter.waitFor(2, TimeUnit.SECONDS));
    assertTrue("must be killed", adapter.waitFor(10, TimeUnit.SECONDS));
  }

  @Test
  public void hangingAdapterIsKilledAfterGameDisconnects() throws Exception {
    ReflectionTestUtils.setField(instance, "process", startFakeAdapter());
    ReflectionTestUtils.setField(instance, "peer", peer);

    instance.onIceAdapterStateChanged(new IceAdapterStateChanged("Disconnected"));

    assertTrue("must be killed", adapter.waitFor(12, TimeUnit.SECONDS));
  }

  @Test
  public void lateDisconnectDoesNotKillAdapterThatIsStillStarting() throws Exception {
    ReflectionTestUtils.setField(instance, "process", startFakeAdapter());

    instance.onIceAdapterStateChanged(new IceAdapterStateChanged("Disconnected"));

    assertFalse("must be left alone", adapter.waitFor(7, TimeUnit.SECONDS));
  }

  @Test
  public void hangingAdapterIsGoneWhenDestroyReturns() throws Exception {
    ReflectionTestUtils.setField(instance, "process", startFakeAdapter());

    instance.destroy();

    assertTrue("must be killed before the client exits", adapter.waitFor(1, TimeUnit.SECONDS));
  }

  @Test
  public void adapterThatExitsByItselfIsNotKilled() throws Exception {
    Thread killer = IceAdapterImpl.killUnlessExited(startFakeAdapter("200"), 20_000);

    killer.join(20_000);

    assertEquals(0, adapter.exitValue());
  }

  @Test
  public void stopWithoutAdapterDoesNothing() throws Exception {
    instance.stop();
    instance.destroy();
  }
}
