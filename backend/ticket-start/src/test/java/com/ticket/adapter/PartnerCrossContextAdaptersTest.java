package com.ticket.adapter;

import com.ticket.booking.infrastructure.persistence.repository.SpringDataBookingRepository;
import com.ticket.catalog.domain.model.SeatType;
import com.ticket.catalog.domain.model.Station;
import com.ticket.catalog.domain.model.Trip;
import com.ticket.catalog.domain.repository.StationRepository;
import com.ticket.catalog.domain.repository.TripRepository;
import com.ticket.catalog.infrastructure.cache.TripRedisCacheService;
import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataTripRepository;
import com.ticket.identity.domain.model.User;
import com.ticket.identity.domain.model.UserRole;
import com.ticket.identity.domain.model.UserStatus;
import com.ticket.identity.domain.repository.UserRepository;
import com.ticket.partner.domain.port.UnsettledTripDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Partner Cross-Context Adapters Unit Tests")
class PartnerCrossContextAdaptersTest {

    @Mock
    private SpringDataTripRepository tripRepository;
    @Mock
    private SpringDataBookingRepository bookingRepository;
    @Mock
    private TripRepository domainTripRepository;
    @Mock
    private StationRepository stationRepository;
    @Mock
    private TripRedisCacheService tripRedisCacheService;
    @Mock
    private UserRepository userRepository;

    private PartnerCatalogPortAdapter catalogAdapter;
    private PartnerIdentityPortAdapter identityAdapter;

    @BeforeEach
    void setUp() {
        catalogAdapter = new PartnerCatalogPortAdapter(
                tripRepository, bookingRepository, domainTripRepository, stationRepository, tripRedisCacheService
        );
        identityAdapter = new PartnerIdentityPortAdapter(userRepository);
    }

    @Test
    @DisplayName("CatalogAdapter - Check overlap and find operator ID")
    void testCatalogAdapterBasic() {
        when(tripRepository.checkVehicleScheduleOverlap(any(), any(), any(), any())).thenReturn(true);
        boolean overlap = catalogAdapter.checkVehicleScheduleOverlap(1L, LocalDateTime.now(), LocalDateTime.now().plusHours(5), null);
        assertTrue(overlap);

        TripJpaEntity trip = new TripJpaEntity();
        trip.setId(10L);
        trip.setOperatorId(55L);
        trip.setSettlementStatus("UNSETTLED");
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.findSettlementStatusForUpdate(10L)).thenReturn(Optional.of("UNSETTLED"));

        Optional<Long> opId = catalogAdapter.findOperatorIdByTripId(10L);
        assertTrue(opId.isPresent());
        assertEquals(55L, opId.get());
        assertFalse(catalogAdapter.isTripSettled(10L));

        when(tripRepository.findSettlementStatusForUpdate(10L)).thenReturn(Optional.of("SETTLED"));
        assertTrue(catalogAdapter.isTripSettled(10L));
        verify(tripRepository, times(2)).findSettlementStatusForUpdate(10L);
        verify(tripRepository, times(1)).findById(10L);
    }

    @Test
    @DisplayName("CatalogAdapter - Find unsettled trips and mark settled")
    void testCatalogAdapterSettlementFlow() {
        TripJpaEntity trip = new TripJpaEntity();
        trip.setId(101L);
        trip.setOperatorId(2L);
        trip.setDepartureTime(LocalDateTime.now().minusHours(3));
        trip.setSettlementStatus("UNSETTLED");

        when(tripRepository.findUnsettledTripsBefore(any())).thenReturn(List.of(trip));
        when(bookingRepository.sumConfirmedAmountByTripId(101L)).thenReturn(BigDecimal.valueOf(1500000));
        when(tripRepository.findById(101L)).thenReturn(Optional.of(trip));

        List<UnsettledTripDto> list = catalogAdapter.findUnsettledTripsBefore(LocalDateTime.now());
        assertEquals(1, list.size());
        assertEquals(101L, list.get(0).tripId());

        BigDecimal total = catalogAdapter.getTotalTicketSalesByTripId(101L);
        assertEquals(BigDecimal.valueOf(1500000), total);

        catalogAdapter.markTripSettled(101L);
        assertEquals("SETTLED", trip.getSettlementStatus());
        verify(tripRepository, times(1)).save(trip);
    }

    @Test
    @DisplayName("IdentityAdapter - Find user ID and grant ROLE_OPERATOR")
    void testIdentityAdapterGrantRole() {
        User user = User.builder()
                .id(20L)
                .username("partner_boss")
                .role(UserRole.ROLE_CUSTOMER)
                .build();
        when(userRepository.findByUsername("partner_boss")).thenReturn(Optional.of(user));
        when(userRepository.findById(20L)).thenReturn(Optional.of(user));

        Optional<Long> uid = identityAdapter.findUserIdByUsername("partner_boss");
        assertTrue(uid.isPresent());
        assertEquals(20L, uid.get());

        identityAdapter.grantOperatorRole(20L);
        assertEquals(UserRole.ROLE_OPERATOR, user.getRole());
        verify(userRepository, times(1)).save(user);
    }

    @Test
    @DisplayName("BE-CRIT-01: createPartnerTrip generates full seat matrix from Vehicle config via Trip domain and evicts search cache")
    void testCreatePartnerTripGeneratesSeatMatrixAndEvictsCache() {
        Station dep = Station.builder().id(1L).code("SGN").name("Ben Xe Mien Dong").city("Ho Chi Minh").build();
        Station arr = Station.builder().id(2L).code("DLT").name("Ben Xe Da Lat").city("Da Lat").build();

        when(domainTripRepository.existsByTripCode("FUTA-DL-01")).thenReturn(false);
        when(stationRepository.findById(1L)).thenReturn(Optional.of(dep));
        when(stationRepository.findById(2L)).thenReturn(Optional.of(arr));
        when(domainTripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(888L);
            return t;
        });

        LocalDateTime depTime = LocalDateTime.now().plusDays(1);
        LocalDateTime arrTime = depTime.plusHours(6);

        Long createdTripId = catalogAdapter.createPartnerTrip(
                10L, 5L, "futa-dl-01", 1L, 2L, depTime, arrTime, BigDecimal.valueOf(280000), 8, 4, 2
        );

        assertEquals(888L, createdTripId);

        ArgumentCaptor<Trip> tripCaptor = ArgumentCaptor.forClass(Trip.class);
        verify(domainTripRepository, times(1)).save(tripCaptor.capture());
        Trip savedTrip = tripCaptor.getValue();

        assertEquals("FUTA-DL-01", savedTrip.getTripCode());
        assertEquals(32, savedTrip.getTotalSeats());
        assertNotNull(savedTrip.getSeats());
        assertEquals(32, savedTrip.getSeats().size());
        long vipCount = savedTrip.getSeats().stream().filter(s -> s.getSeatType() == SeatType.VIP).count();
        long standardCount = savedTrip.getSeats().stream().filter(s -> s.getSeatType() == SeatType.STANDARD).count();
        assertEquals(8, vipCount);
        assertEquals(24, standardCount);
        verify(tripRedisCacheService, times(1)).evictAllSearchCaches();
        verify(tripRepository, never()).save(any(TripJpaEntity.class));
    }

    @Test
    @DisplayName("BE-HIGH-02: provisionOperatorUser creates real active ROLE_OPERATOR user account")
    void testProvisionOperatorUserCreatesRealUser() {
        when(userRepository.existsByUsername("op_0301234567")).thenReturn(false);
        when(userRepository.existsByEmail("contact@futa.vn")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(555L);
            return u;
        });

        Long userId = identityAdapter.provisionOperatorUser("0301234567", "contact@futa.vn", "Phuong Trang", "19006067");
        assertEquals(555L, userId);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(userCaptor.capture());
        User created = userCaptor.getValue();
        assertEquals("op_0301234567", created.getUsername());
        assertEquals("contact@futa.vn", created.getEmail());
        assertEquals(UserRole.ROLE_OPERATOR, created.getRole());
        assertEquals(UserStatus.ACTIVE, created.getStatus());
        assertNotNull(created.getPasswordHash());
        assertTrue(created.getPasswordHash().startsWith("$2"));
    }
}
