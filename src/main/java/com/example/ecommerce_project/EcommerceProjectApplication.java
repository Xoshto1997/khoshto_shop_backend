package com.example.ecommerce_project;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class EcommerceProjectApplication {

	public static void main(String[] args) {

		SpringApplication.run(EcommerceProjectApplication.class, args);
	}

}
