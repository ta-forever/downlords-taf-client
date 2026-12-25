package com.faforever.client.remote;

import com.faforever.client.api.FafApiAccessor;
import com.faforever.client.api.FafApiAccessorImpl;
import com.faforever.client.api.JsonApiErrorHandler;
import com.faforever.client.api.JsonApiMessageConverter;
import com.faforever.client.api.dto.FeaturedModVersion;
import com.faforever.client.config.CacheConfig;
import com.faforever.client.config.ClientProperties;
import com.faforever.client.i18n.I18n;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.preferences.PreferencesService;
import com.google.common.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestOperations;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A client that cached the featured mod list before a mod release must still recognise replays of the new
 * version. Runs against the real cache configuration, since the fix depends on the refresh replacing the
 * very entry that getFeaturedMods() reads.
 */
public class FafServiceFeaturedModRefreshTest {

  private static final String OLD_HASH = "91134c0c08ef0e01c08790c793c04a0c";
  private static final String NEW_HASH = "e0c8db7b50c3d6e802b71fead1cae2bf";

  private final AtomicInteger requests = new AtomicInteger();
  private List<FeaturedModVersion> apiVersions;
  private boolean apiDown;
  private AnnotationConfigApplicationContext context;
  private FafService instance;

  @Before
  public void setUp() {
    RestOperations restOperations = mock(RestOperations.class, invocation -> {
      if (!invocation.getMethod().getName().equals("getForObject")) {
        return null;
      }
      requests.incrementAndGet();
      if (apiDown) {
        throw new IllegalStateException("API is down");
      }
      com.faforever.client.api.dto.FeaturedMod mod = new com.faforever.client.api.dto.FeaturedMod();
      mod.setId("3");
      mod.setTechnicalName("taesc");
      mod.setVersions(apiVersions);
      return List.of(mod);
    });

    ClientProperties clientProperties = new ClientProperties();
    clientProperties.getApi().setBaseUrl("http://api.invalid");
    clientProperties.getApi().setMaxPageSize(10_000);

    context = new AnnotationConfigApplicationContext();
    context.register(CacheConfig.class);
    context.registerBean(FafApiAccessorImpl.class, () -> new FafApiAccessorImpl(mock(EventBus.class),
        mock(RestTemplateBuilder.class), clientProperties, mock(JsonApiMessageConverter.class),
        mock(JsonApiErrorHandler.class)) {
      @Override
      public void afterPropertiesSet() {
      }
    });
    context.refresh();

    FafApiAccessor accessor = context.getBean(FafApiAccessor.class);
    Object target = AopTestUtils.getTargetObject(accessor);
    ReflectionTestUtils.setField(target, FafApiAccessorImpl.class, "restOperations", restOperations, null);
    ReflectionTestUtils.setField(target, FafApiAccessorImpl.class, "authorizedLatch", new CountDownLatch(0), null);

    I18n i18n = mock(I18n.class);
    when(i18n.getWithDefault(any(), anyString())).thenReturn("Escalation");
    instance = new FafService(mock(PreferencesService.class), mock(FafServerAccessor.class), accessor,
        mock(EventBus.class), i18n);

    apiVersions = List.of(version(OLD_HASH, "10.2"));
    assertThat(findDisplayName(OLD_HASH), is("10.2"));
    assertThat(requests.get(), is(1));
  }

  @After
  public void tearDown() {
    context.close();
  }

  @Test
  public void findsVersionReleasedAfterTheListWasCached() {
    apiVersions = List.of(version(OLD_HASH, "10.2"), version(NEW_HASH, "10.3"));

    assertThat(findDisplayName(NEW_HASH), is("10.3"));
    assertThat("the version prompt offers the refreshed list too",
        instance.getFeaturedMods().join().get(0).getVersions().size(), is(2));
    assertThat(requests.get(), is(2));
  }

  @Test
  public void knownHashDoesNotRefresh() {
    assertThat(findDisplayName(OLD_HASH), is("10.2"));
    assertThat(requests.get(), is(1));
  }

  @Test
  public void unknownHashesRefreshOnlyOnce() {
    assertThat(instance.findFeaturedModByTaDemoModHash("unknown1").join(), is(nullValue()));
    assertThat(instance.findFeaturedModByTaDemoModHash("unknown2").join(), is(nullValue()));
    assertThat(requests.get(), is(2));
  }

  @Test
  public void failedRefreshKeepsTheCachedList() {
    apiDown = true;

    assertThat(instance.findFeaturedModByTaDemoModHash(NEW_HASH).join(), is(nullValue()));
    assertThat(findDisplayName(OLD_HASH), is("10.2"));
  }

  private String findDisplayName(String hash) {
    FeaturedMod featuredMod = instance.findFeaturedModByTaDemoModHash(hash).join();
    return featuredMod.getVersions().get(0).getDisplayName();
  }

  private static FeaturedModVersion version(String taHash, String displayName) {
    FeaturedModVersion version = new FeaturedModVersion();
    version.setTaHash(taHash);
    version.setDisplayName(displayName);
    return version;
  }
}
