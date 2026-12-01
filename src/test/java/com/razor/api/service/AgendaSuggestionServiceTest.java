package com.razor.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.razor.api.model.Appointment;
import com.razor.api.model.AttendanceStatus;
import com.razor.api.model.Professional;
import com.razor.api.model.ServiceOffering;
import com.razor.api.repository.AppointmentRepository;
import com.razor.api.repository.ProfessionalRepository;
import com.razor.api.repository.ServiceOfferingRepository;
import com.razor.api.tenant.TenantContext;
import com.razor.api.util.AppointmentDates;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Atalhos do novo agendamento no painel")
class AgendaSuggestionServiceTest {

    private static final UUID SHOP = UUID.randomUUID();
    private static final UUID CORTE = UUID.randomUUID();
    private static final UUID ANA = UUID.randomUUID();
    private static final String FONE = "5511988887777";

    @Mock private AgendaAvailabilityService availabilityService;
    @Mock private ServiceOfferingRepository serviceRepository;
    @Mock private ProfessionalRepository professionalRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ServiceOfferingRepository pricingRepo;

    private AgendaSuggestionService service;
    private final List<Appointment> historico = new ArrayList<>();
    private final LocalDate hoje = AppointmentDates.today();

    @BeforeEach
    void setUp() {
        TenantContext.set(SHOP);
        ServiceOffering corte = ServiceOffering.builder().id(CORTE).barbershopId(SHOP).name("Corte")
                .durationMinutes(45).active(true).build();
        when(pricingRepo.findByBarbershopIdAndActiveTrue(SHOP)).thenReturn(List.of(corte));
        when(serviceRepository.findById(CORTE)).thenReturn(Optional.of(corte));
        when(serviceRepository.findByBarbershopIdAndActiveTrue(SHOP)).thenReturn(List.of(corte));
        when(professionalRepository.findById(ANA)).thenReturn(Optional.of(Professional.builder()
                .id(ANA).barbershopId(SHOP).name("Ana").active(true).build()));
        when(appointmentRepository.findByBarbershopIdAndCustomerPhoneIn(eq(SHOP), any())).thenReturn(historico);
        service = new AgendaSuggestionService(availabilityService, serviceRepository, professionalRepository,
                appointmentRepository, new PricingService(pricingRepo));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void visita(LocalDate d, String hora, String servico, AttendanceStatus status) {
        historico.add(Appointment.builder().barbershopId(SHOP).customerPhone(FONE).professionalId(ANA)
                .appointmentDate(d).appointmentTime(LocalTime.parse(hora)).service(servico)
                .attendanceStatus(status).build());
    }

    @Test
    @DisplayName("último atendimento: o mais recente que já passou, sem contar falta, com o serviço do catálogo")
    void lastVisit() {
        visita(hoje.minusDays(40), "10:00", "Barba", AttendanceStatus.ATTENDED);
        visita(hoje.minusDays(10), "15:00", "corte", AttendanceStatus.ATTENDED);
        visita(hoje.minusDays(3), "09:00", "Barba", AttendanceStatus.NO_SHOW);
        visita(hoje.plusDays(5), "11:00", "Corte", null);

        var v = service.lastVisit(FONE).orElseThrow();
        assertThat(v.service()).isEqualTo("corte");
        assertThat(v.serviceId()).isEqualTo(CORTE);
        assertThat(v.professionalId()).isEqualTo(ANA);
        assertThat(v.professionalName()).isEqualTo("Ana");
        assertThat(v.date()).isEqualTo(hoje.minusDays(10));
        assertThat(v.upcomingDate()).isEqualTo(hoje.plusDays(5));
        assertThat(v.upcomingTime()).isEqualTo("11:00");
    }

    @Test
    @DisplayName("serviço que saiu do catálogo e barbeiro inativo não são sugeridos")
    void lastVisitStale() {
        visita(hoje.minusDays(10), "15:00", "Combo antigo", AttendanceStatus.ATTENDED);
        when(professionalRepository.findById(ANA)).thenReturn(Optional.of(Professional.builder()
                .id(ANA).barbershopId(SHOP).name("Ana").active(false).build()));
        var v = service.lastVisit(FONE).orElseThrow();
        assertThat(v.service()).isEqualTo("Combo antigo");
        assertThat(v.serviceId()).isNull();
        assertThat(v.professionalId()).isNull();
        assertThat(v.upcomingDate()).isNull();
    }

    @Test
    @DisplayName("cliente sem histórico devolve vazio")
    void noHistory() {
        assertThat(service.lastVisit(FONE)).isEmpty();
        assertThat(service.lastVisit("")).isEmpty();
    }

    @Test
    @DisplayName("sugestões usam a duração do catálogo e a grade do barbeiro")
    void suggestions() {
        LocalDate dia = hoje.plusDays(1);
        when(availabilityService.horariosLivres(dia, 45, ANA)).thenReturn(List.of(LocalTime.of(9, 0), LocalTime.of(14, 30)));
        when(availabilityService.proximosLivres(eq(hoje), anyInt(), eq(45), eq(ANA), any(), anyInt(), anyInt()))
                .thenReturn(List.of(new AgendaAvailabilityService.Sugestao(hoje, LocalTime.of(16, 0))));
        var s = service.suggestions(CORTE, ANA, dia);
        assertThat(s.durationMinutes()).isEqualTo(45);
        assertThat(s.free()).containsExactly("09:00", "14:30");
        assertThat(s.next()).containsExactly(new AgendaSuggestionService.Slot(hoje, "16:00"));
    }

    @Test
    @DisplayName("serviço de outra barbearia não é aceito")
    void otherShop() {
        UUID alheio = UUID.randomUUID();
        when(serviceRepository.findById(alheio)).thenReturn(Optional.of(ServiceOffering.builder()
                .id(alheio).barbershopId(UUID.randomUUID()).name("Corte").active(true).build()));
        assertThatThrownBy(() -> service.suggestions(alheio, null, null)).isInstanceOf(NotFoundException.class);
    }
}
