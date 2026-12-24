package com.example.order_service;

import org.springframework.scheduling.annotation.EnableScheduling;
import com.example.order_service.client.RemoteClients;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(
		scanBasePackages = {
				"com.example.order_service",
				"com.example.campusdashcommon"
		}
)
@EnableScheduling
@EnableFeignClients(
		clients = {
				RemoteClients.RestaurantClient.class,
				RemoteClients.PaymentClient.class,
				RemoteClients.DeliveryClient.class
		}
)
public class OrderServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(
				OrderServiceApplication.class,
				args
		);
	}
}
