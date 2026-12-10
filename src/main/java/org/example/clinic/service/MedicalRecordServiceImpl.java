package org.example.clinic.service;

import org.example.clinic.dao.MedicalRecordDao;
import org.example.clinic.dao.PrescriptionDao;
import org.example.clinic.dao.PrescriptionItemDao;
import org.example.clinic.entity.MedicalRecord;
import org.example.clinic.entity.Appointment;
import org.example.clinic.entity.AppointmentStatus;
import org.example.clinic.entity.Prescription;
import org.example.clinic.entity.PrescriptionItem;
import org.example.clinic.entity.PrescriptionStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class MedicalRecordServiceImpl implements MedicalRecordService {

    private final MedicalRecordDao medicalRecordDao;
    private final PrescriptionDao prescriptionDao;
    private final PrescriptionItemDao prescriptionItemDao;
    private final AppointmentService appointmentService;

    public MedicalRecordServiceImpl(MedicalRecordDao medicalRecordDao,
                                    PrescriptionDao prescriptionDao,
                                    PrescriptionItemDao prescriptionItemDao,
                                    AppointmentService appointmentService) {
        this.medicalRecordDao = medicalRecordDao;
        this.prescriptionDao = prescriptionDao;
        this.prescriptionItemDao = prescriptionItemDao;
        this.appointmentService = appointmentService;
    }

    @Override
    public MedicalRecord save(MedicalRecord record) {
        medicalRecordDao.save(record);
        return record;
    }

    @Override
    @Transactional
    public MedicalRecord saveWithPrescription(MedicalRecord record, List<PrescriptionItem> items) {
        medicalRecordDao.save(record);
        if (items != null && !items.isEmpty()) createPrescription(record.getId(), items);
        return record;
    }

    @Override
    @Transactional
    public MedicalRecord saveConsultation(MedicalRecord record, List<PrescriptionItem> items) {
        Appointment appointment = appointmentService.findById(record.getAppointmentId())
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found."));
        if (appointment.getDoctorId() == null || !appointment.getDoctorId().equals(record.getDoctorId())) {
            throw new SecurityException("This appointment is not assigned to this doctor.");
        }
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException("The appointment has not been paid or has already been completed.");
        }
        if (medicalRecordDao.findByAppointmentId(record.getAppointmentId()).isPresent()) {
            throw new IllegalStateException("A medical record already exists for this appointment.");
        }

        medicalRecordDao.save(record);
        if (items != null && !items.isEmpty()) createPrescription(record.getId(), items);
        appointmentService.done(appointment.getId());
        return record;
    }

    @Override
    public Optional<MedicalRecord> findById(Integer id) {
        return medicalRecordDao.findById(id);
    }

    @Override
    public Optional<MedicalRecord> findByAppointmentId(Integer appointmentId) {
        return medicalRecordDao.findByAppointmentId(appointmentId);
    }

    @Override
    public List<MedicalRecord> findByDoctorId(Integer doctorId) {
        return medicalRecordDao.findByDoctorId(doctorId);
    }

    @Override
    public List<MedicalRecord> findByPatientId(Integer patientUserId) {
        return medicalRecordDao.findByPatientUserId(patientUserId);
    }

    @Override
    public Prescription createPrescription(Integer medicalRecordId, List<PrescriptionItem> items) {
        Prescription prescription = Prescription.builder()
                .medicalRecordId(medicalRecordId)
                .status(PrescriptionStatus.PENDING)
                .build();
        prescriptionDao.save(prescription);

        for (PrescriptionItem item : items) {
            item.setPrescriptionId(prescription.getId());
            prescriptionItemDao.save(item);
        }
        prescription.setItems(items);
        return prescription;
    }

    @Override
    public Optional<Prescription> findPrescriptionByMedicalRecordId(Integer medicalRecordId) {
        return prescriptionDao.findByMedicalRecordId(medicalRecordId);
    }

    @Override
    public List<Prescription> findPrescriptionsByStatus(PrescriptionStatus status) {
        return prescriptionDao.findByStatus(status);
    }

    @Override
    public List<PrescriptionItem> findPrescriptionItems(Integer prescriptionId) {
        return prescriptionItemDao.findByPrescriptionId(prescriptionId);
    }
}
