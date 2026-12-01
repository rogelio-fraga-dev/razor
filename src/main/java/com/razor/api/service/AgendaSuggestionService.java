package com.razor.api.service;

import com.razor.api.model.Appointment;
import com.razor.api.model.AttendanceStatus;
import com.razor.api.model.Professional;
import com.razor.api.model.ServiceOffering;
import com.razor.api.repository.AppointmentRepository;
import com.razor.api.repository.ProfessionalRepository;
import com.razor.api.repository.ServiceOfferingRepository;
import com.razor.api.tenant.TenantContext;
import com.razor.api.util.AppointmentDates;
import com.razor.api.util.PhoneNumbers;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Atalhos do "novo agendamento" do painel (passo 2b): os horarios livres do barbeiro no dia, os
 * proximos livres quando o escolhido nao serve, e o ultimo atendimento do cliente para "repetir".
 *
 * <p>So leitura. A grade e a mesma do bot e do site ({@link AgendaAvailabilityService}); gravar
 * continua no {@link AgendaPanelService#create}, que confere tudo de novo sob a trava da agenda.
 */
@Service
@RequiredArgsConstructor
public class AgendaSuggestionService {

    /** Quantos "proximos livres" a tela mostra, e de quantos dias a frente. */
    static final int PROXIMOS = 6;
    static final int PROXIMOS_POR_DIA = 2;
    static final int DIAS = 14;

    private final AgendaAvailabilityService availabilityService;
    private final ServiceOfferingRepository serviceRepository;
    private final ProfessionalRepository professionalRepository;
    private final AppointmentRepository appointmentRepository;
    private final PricingService pricingService;

    /** Um horario: dia e hora ("HH:mm"). */
    public record Slot(LocalDate date, String time) {
    }

    /**
     * @param free livres do barbeiro no dia pedido, pela duracao do servico
     * @param next os proximos livres a partir de hoje (para quando o dia pedido esta cheio)
     */
    public record Suggestions(LocalDate date, int durationMinutes, List<String> free, List<Slot> next) {
    }

    /**
     * O que o cliente fez da ultima vez e se ja tem horario marcado.
     *
     * @param serviceId      o servico do catalogo com o mesmo nome; {@code null} quando o
     *                       atendimento foi de um nome que nao esta mais no catalogo (ex.: combo antigo)
     * @param professionalId o barbeiro, se ainda ativo
     * @param upcomingDate   o proximo horario ja marcado, se houver (para nao marcar duas vezes)
     */
    public record LastVisit(String service, UUID serviceId, UUID professionalId, String professionalName,
                            LocalDate date, LocalDate upcomingDate, String upcomingTime, String upcomingService) {
    }

    public Suggestions suggestions(UUID serviceId, UUID professionalId, LocalDate date) {
        UUID shop = TenantContext.getCurrent();
        ServiceOffering service = serviceRepository.findById(serviceId)
                .filter(s -> shop.equals(s.getBarbershopId()) && s.isActive())
                .orElseThrow(() -> new NotFoundException("Serviço não encontrado."));
        if (professionalId != null && professionalRepository.findById(professionalId)
                .filter(p -> shop.equals(p.getBarbershopId())).isEmpty()) {
            throw new NotFoundException("Barbeiro não encontrado.");
        }
        int mins = pricingService.quoter().duration(service.getName());
        int duration = mins > 0 ? mins : AgendaAvailabilityService.SLOT_MINUTES;
        LocalDate day = date != null ? date : AppointmentDates.today();

        List<String> free = availabilityService.horariosLivres(day, duration, professionalId).stream()
                .map(AppointmentDates::formatTime).toList();
        List<Slot> next = availabilityService.proximosLivres(AppointmentDates.today(), DIAS, duration, professionalId,
                        null, PROXIMOS, PROXIMOS_POR_DIA).stream()
                .map(s -> new Slot(s.date(), AppointmentDates.formatTime(s.time())))
                .toList();
        return new Suggestions(day, duration, free, next);
    }

    /** {@link Optional#empty()} quando o telefone nunca teve horario aqui. */
    public Optional<LastVisit> lastVisit(String phone) {
        Set<String> phones = PhoneNumbers.variants(phone);
        if (phones.isEmpty()) return Optional.empty();
        UUID shop = TenantContext.getCurrent();
        List<Appointment> all = appointmentRepository.findByBarbershopIdAndCustomerPhoneIn(shop, phones);
        if (all.isEmpty()) return Optional.empty();

        LocalDateTime now = LocalDateTime.now(AppointmentDates.ZONE);
        Comparator<Appointment> byWhen = Comparator.comparing(AgendaSuggestionService::when);
        Optional<Appointment> last = all.stream()
                .filter(a -> a.getAttendanceStatus() != AttendanceStatus.NO_SHOW)
                .filter(a -> when(a).isBefore(now))
                .max(byWhen);
        Optional<Appointment> upcoming = all.stream()
                .filter(a -> !when(a).isBefore(now))
                .min(byWhen);
        if (last.isEmpty() && upcoming.isEmpty()) return Optional.empty();

        String service = last.map(Appointment::getService).orElse(null);
        UUID serviceId = service == null ? null : serviceRepository.findByBarbershopIdAndActiveTrue(shop).stream()
                .filter(s -> s.getName() != null && s.getName().equalsIgnoreCase(service.trim()))
                .map(ServiceOffering::getId)
                .findFirst().orElse(null);
        Professional pro = last.map(Appointment::getProfessionalId)
                .flatMap(professionalRepository::findById)
                .filter(p -> shop.equals(p.getBarbershopId()) && p.isActive())
                .orElse(null);

        return Optional.of(new LastVisit(
                service, serviceId,
                pro == null ? null : pro.getId(), pro == null ? null : pro.getName(),
                last.map(Appointment::getAppointmentDate).orElse(null),
                upcoming.map(Appointment::getAppointmentDate).orElse(null),
                upcoming.map(Appointment::getAppointmentTime).map(AppointmentDates::formatTime).orElse(null),
                upcoming.map(Appointment::getService).orElse(null)));
    }

    /** Horario nulo (legado) conta como o comeco do dia. */
    private static LocalDateTime when(Appointment a) {
        LocalDate d = a.getAppointmentDate() != null ? a.getAppointmentDate() : LocalDate.MIN;
        LocalTime t = a.getAppointmentTime() != null ? a.getAppointmentTime() : LocalTime.MIN;
        return LocalDateTime.of(d, t);
    }
}
