package org.example.clinic.dao;

import org.example.clinic.entity.RescheduleOffer;
import org.example.clinic.service.RescheduleOfferView;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RescheduleOfferDao {
    void save(RescheduleOffer offer);
    Optional<RescheduleOffer> findById(Integer id);
    Optional<RescheduleOffer> lockById(Integer id);
    Optional<Integer> findPatientId(Integer offerId);
    List<RescheduleOfferView> findOpenByAppointmentIds(Collection<Integer> appointmentIds, LocalDateTime now);
    long countOpenByAppointmentIds(Collection<Integer> appointmentIds, LocalDateTime now);
    boolean markAccepted(Integer offerId, Integer appointmentId, LocalDateTime now);
    boolean markExpired(Integer offerId, Integer appointmentId, LocalDateTime now);
    boolean markUnavailable(Integer offerId, Integer appointmentId);
    int expireOffers(LocalDateTime now);
    void supersedeOfferedByAppointment(Integer appointmentId);
}
