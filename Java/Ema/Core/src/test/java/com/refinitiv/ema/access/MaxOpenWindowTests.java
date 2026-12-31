/*|-----------------------------------------------------------------------------
 *|            This source code is provided under the Apache 2.0 license
 *|  and is provided AS IS with no warranty or guarantee of fit for purpose.
 *|                See the project's LICENSE.md for details.
 *|           Copyright (C) 2026 LSEG. All rights reserved.
 *|-----------------------------------------------------------------------------
 */

package com.refinitiv.ema.access;

import static java.util.Arrays.asList;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.refinitiv.ema.rdm.EmaRdm;

/** Tests the consumer setting MaxOpenWindow, the maximum number of item requests per service that wait for an answer of the provider. */
public class MaxOpenWindowTests
{
    private static final String PROVIDER_CONFIG = "./src/test/resources/com/refinitiv/ema/unittest/OmmConsumerTests/EmaConfigTest.xml";
    private static final String PORT = "19021";
    private static final String SERVICE = "DIRECT_FEED";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final ProviderClient providerClient = new ProviderClient();
    private final BlockingQueue<String> refreshes = new LinkedBlockingQueue<>();
    private OmmProvider provider;
    private OmmConsumer consumer;

    @Before
    public void startProvider()
    {
        provider = EmaFactory.createOmmProvider(
                EmaFactory.createOmmIProviderConfig(PROVIDER_CONFIG).providerName("Provider_1").port(PORT), providerClient);
    }

    @After
    public void tearDown()
    {
        if (consumer != null)
            consumer.uninitialize();
        provider.uninitialize();
    }

    @Test
    public void maxOpenWindowInConfigurationFile() throws Exception
    {
        File file = folder.newFile("EmaConfig.xml");
        Files.write(file.toPath(), ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<EmaConfig><ConsumerGroup><DefaultConsumer value=\"Consumer_1\"/><ConsumerList><Consumer>"
                + "<Name value=\"Consumer_1\"/><Channel value=\"Channel_1\"/><MaxOpenWindow value=\"2\"/>"
                + "</Consumer></ConsumerList></ConsumerGroup><ChannelGroup><ChannelList><Channel>"
                + "<Name value=\"Channel_1\"/><ChannelType value=\"ChannelType::RSSL_SOCKET\"/>"
                + "<Host value=\"localhost\"/><Port value=\"" + PORT + "\"/>"
                + "</Channel></ChannelList></ChannelGroup></EmaConfig>\n").getBytes(StandardCharsets.UTF_8));
        startConsumer(EmaFactory.createOmmConsumerConfig(file.getPath()));

        requestItems("A", "B", "C", "D");
        assertOnlyTwoRequestsAtATime();
    }

    @Test
    public void maxOpenWindowInProgrammaticConfiguration() throws Exception
    {
        startConsumer(programmaticConfig(2));

        requestItems("A", "B", "C", "D");
        assertOnlyTwoRequestsAtATime();
    }

    @Test
    public void noMaxOpenWindowByDefault() throws Exception
    {
        startConsumer(EmaFactory.createOmmConsumerConfig().host("localhost:" + PORT));

        requestItems("A", "B", "C", "D");
        assertEquals(asList("A", "B", "C", "D"), requestsReceived(4));
    }

    @Test
    public void negativeMaxOpenWindowIsIgnored() throws Exception
    {
        startConsumer(programmaticConfig(-1));

        requestItems("A", "B", "C", "D");
        assertEquals(asList("A", "B", "C", "D"), requestsReceived(4));
    }

    /** All items are requested again after a reconnect. This is when a limit is needed the most. */
    @Test
    public void maxOpenWindowAfterReconnect() throws Exception
    {
        startConsumer(programmaticConfig(2));
        requestItems("A", "B", "C", "D");
        assertOnlyTwoRequestsAtATime();

        provider.uninitialize();
        startProvider();
        List<String> received = requestsReceived(2);
        assertNoRequest();
        received.forEach(this::answer);
        received.addAll(requestsReceived(2));
        Collections.sort(received);
        assertEquals(asList("A", "B", "C", "D"), received);
    }

    private void assertOnlyTwoRequestsAtATime() throws InterruptedException
    {
        assertEquals(asList("A", "B"), requestsReceived(2));
        assertNoRequest();
        answer("A");
        assertEquals(asList("C"), requestsReceived(1));
        assertNoRequest();
        answer("B");
        assertEquals(asList("D"), requestsReceived(1));
        answer("C");
        answer("D");
        for (String item : asList("A", "B", "C", "D"))
            assertEquals(item, refreshes.poll(10, TimeUnit.SECONDS));
    }

    private OmmConsumerConfig programmaticConfig(int maxOpenWindow)
    {
        ElementList consumer = EmaFactory.createElementList();
        consumer.add(EmaFactory.createElementEntry().ascii("Channel", "Channel_1"));
        consumer.add(EmaFactory.createElementEntry().intValue("MaxOpenWindow", maxOpenWindow));
        ElementList channel = EmaFactory.createElementList();
        channel.add(EmaFactory.createElementEntry().ascii("ChannelType", "ChannelType::RSSL_SOCKET"));
        channel.add(EmaFactory.createElementEntry().ascii("Host", "localhost"));
        channel.add(EmaFactory.createElementEntry().ascii("Port", PORT));

        com.refinitiv.ema.access.Map config = EmaFactory.createMap();
        config.add(group("ConsumerGroup", "ConsumerList", "Consumer_1", consumer));
        config.add(group("ChannelGroup", "ChannelList", "Channel_1", channel));
        return EmaFactory.createOmmConsumerConfig().config(config).consumerName("Consumer_1");
    }

    private static MapEntry group(String group, String list, String name, ElementList settings)
    {
        com.refinitiv.ema.access.Map map = EmaFactory.createMap();
        map.add(EmaFactory.createMapEntry().keyAscii(name, MapEntry.MapAction.ADD, settings));
        ElementList elementList = EmaFactory.createElementList();
        elementList.add(EmaFactory.createElementEntry().map(list, map));
        return EmaFactory.createMapEntry().keyAscii(group, MapEntry.MapAction.ADD, elementList);
    }

    private void startConsumer(OmmConsumerConfig config)
    {
        consumer = EmaFactory.createOmmConsumer(config.username("user"));
    }

    private void requestItems(String... items)
    {
        OmmConsumerClient client = new ConsumerClient();
        for (String item : items)
            consumer.registerClient(EmaFactory.createReqMsg().serviceName(SERVICE).name(item), client);
    }

    private List<String> requestsReceived(int number) throws InterruptedException
    {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < number; i++)
            items.add(providerClient.requests.poll(20, TimeUnit.SECONDS));
        return items;
    }

    private void assertNoRequest() throws InterruptedException
    {
        assertNull(providerClient.requests.poll(500, TimeUnit.MILLISECONDS));
    }

    private void answer(String item)
    {
        FieldList fieldList = EmaFactory.createFieldList();
        fieldList.add(EmaFactory.createFieldEntry().real(22, 100, OmmReal.MagnitudeType.EXPONENT_NEG_2));
        provider.submit(EmaFactory.createRefreshMsg().serviceName(SERVICE).name(item).solicited(true).complete(true)
                .state(OmmState.StreamState.OPEN, OmmState.DataState.OK, OmmState.StatusCode.NONE, "").payload(fieldList),
                providerClient.handles.get(item));
    }

    private class ConsumerClient implements OmmConsumerClient
    {
        @Override
        public void onRefreshMsg(RefreshMsg refreshMsg, OmmConsumerEvent consumerEvent)
        {
            refreshes.add(refreshMsg.name());
        }

        @Override public void onUpdateMsg(UpdateMsg updateMsg, OmmConsumerEvent consumerEvent) {}
        @Override public void onStatusMsg(StatusMsg statusMsg, OmmConsumerEvent consumerEvent) {}
        @Override public void onGenericMsg(GenericMsg genericMsg, OmmConsumerEvent consumerEvent) {}
        @Override public void onAckMsg(AckMsg ackMsg, OmmConsumerEvent consumerEvent) {}
        @Override public void onAllMsg(Msg msg, OmmConsumerEvent consumerEvent) {}
    }

    /** Accepts the login and keeps the item requests, which the tests answer. */
    private static class ProviderClient implements OmmProviderClient
    {
        final BlockingQueue<String> requests = new LinkedBlockingQueue<>();
        final Map<String, Long> handles = new ConcurrentHashMap<>();

        @Override
        public void onReqMsg(ReqMsg reqMsg, OmmProviderEvent providerEvent)
        {
            if (reqMsg.domainType() == EmaRdm.MMT_LOGIN)
            {
                providerEvent.provider().submit(EmaFactory.createRefreshMsg().domainType(EmaRdm.MMT_LOGIN)
                        .name(reqMsg.name()).nameType(EmaRdm.USER_NAME).solicited(true).complete(true)
                        .attrib(EmaFactory.createElementList())
                        .state(OmmState.StreamState.OPEN, OmmState.DataState.OK, OmmState.StatusCode.NONE, "Login accepted"),
                        providerEvent.handle());
            }
            else if (reqMsg.domainType() == EmaRdm.MMT_MARKET_PRICE)
            {
                handles.put(reqMsg.name(), providerEvent.handle());
                requests.add(reqMsg.name());
            }
        }

        @Override public void onRefreshMsg(RefreshMsg refreshMsg, OmmProviderEvent providerEvent) {}
        @Override public void onStatusMsg(StatusMsg statusMsg, OmmProviderEvent providerEvent) {}
        @Override public void onGenericMsg(GenericMsg genericMsg, OmmProviderEvent providerEvent) {}
        @Override public void onPostMsg(PostMsg postMsg, OmmProviderEvent providerEvent) {}
        @Override public void onReissue(ReqMsg reqMsg, OmmProviderEvent providerEvent) {}
        @Override public void onClose(ReqMsg reqMsg, OmmProviderEvent providerEvent) {}
        @Override public void onAllMsg(Msg msg, OmmProviderEvent providerEvent) {}
    }
}
