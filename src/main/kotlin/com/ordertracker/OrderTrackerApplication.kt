package com.ordertracker

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class OrderTrackerApplication

fun main(args: Array<String>) {
    runApplication<OrderTrackerApplication>(*args)
}
