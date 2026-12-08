package com.minerva.advisors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Objects;

//Not ready for usage yet
public class NetworkedDevicesAdvisor implements BaseAdvisor {
    int order = 0;
    boolean connected =  false;
    private final RestClient deviceClient;
    final Logger logger = LoggerFactory.getLogger(NetworkedDevicesAdvisor.class);

    String neopixelDeviceUrl;
    boolean neopixelDeviceConnected = false;
    String screenDeviceUrl;
    boolean screenDeviceConnected = false;


    public NetworkedDevicesAdvisor(){
        deviceClient = RestClient.builder().build();

        if (!System.getenv("NEOPIXEL_BASE_URL").isBlank()){
            neopixelDeviceUrl = System.getenv("NEOPIXEL_BASE_URL");
            neopixelDeviceConnected = true;
        }

        if (!System.getenv("SCREEN_BASE_URL").isBlank()){
            screenDeviceUrl = System.getenv("SCREEN_BASE_URL");
            screenDeviceConnected = true;
        }

    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        if (neopixelDeviceConnected) {
            try {
                var response = deviceClient.post().uri(neopixelDeviceUrl + "/LEDS").body("THINKING").retrieve().toEntity(String.class);
                if(!response.getStatusCode().is2xxSuccessful()){
                    logger.warn("Neopixel connection failed");
                }
            } catch (Exception e) {
                logger.warn(e.getMessage());
            }
        }
        //Add Screen bit
        return chatClientRequest;
    }


    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        if (screenDeviceConnected) {
            //TODO: This?
        }

        return callAdvisorChain.nextCall(chatClientRequest);
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        if(neopixelDeviceConnected){
            try {
                var response = deviceClient.post().uri(neopixelDeviceUrl + "/LEDS").body("CLEAR").retrieve().toEntity(String.class);
                if(!response.getStatusCode().is2xxSuccessful()){
                    logger.warn("Neopixel clearing failed");
                }
            } catch (Exception e) {
                logger.warn(e.getMessage());
            }
        }
        //Add screen bit
        return chatClientResponse;
    }

    @Override
    public int getOrder() {
        return this.order;
    }
}
