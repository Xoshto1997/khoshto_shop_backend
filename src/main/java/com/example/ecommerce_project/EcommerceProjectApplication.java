package com.example.ecommerce_project;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync
@EnableScheduling
@SpringBootApplication
//s
public class EcommerceProjectApplication {

	public static void main(String[] args) {

		SpringApplication.run(EcommerceProjectApplication.class, args);
	}

}