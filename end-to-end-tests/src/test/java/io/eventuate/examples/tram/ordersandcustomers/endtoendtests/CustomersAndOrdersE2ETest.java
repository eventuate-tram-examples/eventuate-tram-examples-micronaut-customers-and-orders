package io.eventuate.examples.tram.ordersandcustomers.endtoendtests;

import io.eventuate.examples.tram.ordersandcustomers.commondomain.Money;
import io.eventuate.examples.tram.ordersandcustomers.commondomain.OrderState;
import io.eventuate.examples.tram.ordersandcustomers.customers.webapi.CreateCustomerRequest;
import io.eventuate.examples.tram.ordersandcustomers.customers.webapi.CreateCustomerResponse;
import io.eventuate.examples.tram.ordersandcustomers.orderhistory.common.CustomerView;
import io.eventuate.examples.tram.ordersandcustomers.orderhistory.common.OrderInfo;
import io.eventuate.examples.tram.ordersandcustomers.orders.webapi.CreateOrderRequest;
import io.eventuate.examples.tram.ordersandcustomers.orders.webapi.CreateOrderResponse;
import io.eventuate.examples.tram.ordersandcustomers.orders.webapi.GetOrderResponse;
import io.eventuate.util.test.async.Eventually;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.BlockingHttpClient;
import io.micronaut.http.client.HttpClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CustomersAndOrdersE2ETest {

  private static HttpClient orderService;
  private static HttpClient customerService;
  private static HttpClient orderHistoryService;

  @BeforeAll
  public static void createClients() throws MalformedURLException {
    String hostName = System.getenv().getOrDefault("DOCKER_HOST_IP", "localhost");
    orderService = HttpClient.create(new URL("http://" + hostName + ":8081"));
    customerService = HttpClient.create(new URL("http://" + hostName + ":8082"));
    orderHistoryService = HttpClient.create(new URL("http://" + hostName + ":8083"));
  }

  @AfterAll
  public static void closeClients() {
    orderService.close();
    customerService.close();
    orderHistoryService.close();
  }

  @Test
  public void shouldApprove() {
    Long customerId = createCustomer("Fred", new Money("15.00"));
    Long orderId = createOrder(customerId, new Money("12.34"));
    assertOrderState(orderId, OrderState.APPROVED);
  }

  @Test
  public void shouldReject() {
    Long customerId = createCustomer("Fred", new Money("15.00"));
    Long orderId = createOrder(customerId, new Money("123.34"));
    assertOrderState(orderId, OrderState.REJECTED);
  }

  @Test
  public void shouldRejectForNonExistentCustomerId() {
    Long customerId = System.nanoTime();
    Long orderId = createOrder(customerId, new Money("123.34"));
    assertOrderState(orderId, OrderState.REJECTED);
  }

  @Test
  public void shouldRejectApproveAndKeepOrdersInHistory() {
    Long customerId = createCustomer("John", new Money("1000"));

    Long order1Id = createOrder(customerId, new Money("100"));

    assertOrderState(order1Id, OrderState.APPROVED);

    Long order2Id = createOrder(customerId, new Money("1000"));

    assertOrderState(order2Id, OrderState.REJECTED);

    Eventually.eventually(100, 400, TimeUnit.MILLISECONDS, () -> {
      CustomerView customerView = getCustomerView(customerId);

      Map<Long, OrderInfo> orders = customerView.getOrders();

      assertEquals(2, orders.size());

      assertEquals(OrderState.APPROVED, orders.get(order1Id).getState());
      assertEquals(OrderState.REJECTED, orders.get(order2Id).getState());
    });
  }

  private CustomerView getCustomerView(Long customerId) {
    return blocking(orderHistoryService).retrieve(HttpRequest.GET("/customers/" + customerId), CustomerView.class);
  }

  private Long createCustomer(String name, Money credit) {
    return blocking(customerService).retrieve(HttpRequest.POST("/customers", new CreateCustomerRequest(name, credit)),
            CreateCustomerResponse.class).getCustomerId();
  }

  private Long createOrder(Long customerId, Money orderTotal) {
    return blocking(orderService).retrieve(HttpRequest.POST("/orders", new CreateOrderRequest(customerId, orderTotal)),
            CreateOrderResponse.class).getOrderId();
  }

  private void assertOrderState(Long id, OrderState expectedState) {
    Eventually.eventually(100, 400, TimeUnit.MILLISECONDS, () -> {
      GetOrderResponse order = blocking(orderService).retrieve(HttpRequest.GET("/orders/" + id), GetOrderResponse.class);

      assertEquals(expectedState, order.getOrderState());
    });
  }

  private BlockingHttpClient blocking(HttpClient client) {
    return client.toBlocking();
  }
}
