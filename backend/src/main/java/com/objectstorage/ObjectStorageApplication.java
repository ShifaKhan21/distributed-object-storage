package com.objectstorage;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Distributed Object Storage modular-monolith backend.
 */
@SpringBootApplication
public class ObjectStorageApplication {

    public static void main(String[] args) {
        SpringApplication.run(ObjectStorageApplication.class, args);
    }
}
