package com.example.app.controller;

import com.example.app.dto.request.DispenseRequestMessage;
import com.example.app.config.RabbitMQConfig;
import com.example.app.entity.Location;
import com.example.app.entity.MachineStatus;
import com.example.app.entity.VendingMachine;
import com.example.app.exception.BusinessRuleException;
import com.example.app.repository.VendingMachineRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispenseControllerTest {

    @Mock private RabbitTemplate rabbitTemplate;
    @Mock private VendingMachineRepository machineRepository;
    @InjectMocks private DispenseController controller;

    @Test
    void lockedMachineCannotQueueDispense() {
        VendingMachine machine = machine(MachineStatus.OUT_OF_ORDER);
        when(machineRepository.findById(7L)).thenReturn(Optional.of(machine));

        assertThrows(BusinessRuleException.class,
                () -> controller.dispense(new DispenseRequestMessage("order-1", "7", "A1", false)));

        verify(rabbitTemplate, never()).convertAndSend(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object.class));
    }

    @Test
    void onlineMachineCanQueueDispense() {
        VendingMachine machine = machine(MachineStatus.ONLINE);
        when(machineRepository.findById(7L)).thenReturn(Optional.of(machine));

        var response = controller.dispense(new DispenseRequestMessage("order-1", "7", "A1", false));

        assertEquals(202, response.getStatusCode().value());
        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.DIRECT_EXCHANGE, RabbitMQConfig.DISPENSE_ROUTING_KEY,
                new DispenseRequestMessage("order-1", "7", "A1", false));
    }

    private VendingMachine machine(MachineStatus status) {
        VendingMachine machine = new VendingMachine("FV-TEST-7", "Test", "Model",
                new Location("Site", "Address", "City", null, null), "1");
        machine.changeStatus(status);
        return machine;
    }
}
