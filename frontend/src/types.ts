// Shapes of the API responses, as described in contracts/openapi.

export type Role = 'USER' | 'ADMIN';
export interface Profile { id: string; email: string; fullName: string; role: Role }
export interface Tokens { accessToken: string; expiresIn: number; refreshToken: string }

export type MovieStatus = 'COMING_SOON' | 'NOW_SHOWING' | 'ENDED';
export type AgeRating = 'P' | 'K' | 'T13' | 'T16' | 'T18';
export interface Movie {
  id: string;
  title: string;
  description: string;
  durationMinutes: number;
  ageRating: AgeRating;
  releaseDate: string;
  status: MovieStatus;
  genres: string[];
  /** An HTTPS image on another site. */
  posterUrl?: string | null;
  /** A YouTube link. */
  trailerUrl?: string | null;
}
export type MovieInput = Omit<Movie, 'id'>;
export interface MoviePage { items: Movie[]; page: number; size: number; total: number }
export interface Genre { code: string; name: string }

export type SeatType = 'STANDARD' | 'VIP' | 'COUPLE';
export interface Cinema {
  id: string;
  name: string;
  address: string;
  city: string;
  rooms: { id: string; name: string; seatCount: number }[];
}
export interface Room {
  id: string;
  name: string;
  cinemaId: string;
  cinemaName: string;
  seats: { id: string; row: string; number: number; type: SeatType }[];
}
export interface RoomRowInput { label: string; seats: number; type: SeatType }

export interface Showtime {
  id: string;
  movieId: string;
  movieTitle: string;
  cinemaId: string;
  cinemaName: string;
  roomId: string;
  roomName: string;
  startsAt: string;
  endsAt: string;
  status: 'SCHEDULED' | 'CANCELLED';
  prices: Record<string, number>;
}

export interface Seat {
  seatId: string;
  label: string;
  type: SeatType;
  price: number;
  available: boolean;
}

export type BookingStatus = 'PENDING_PAYMENT' | 'CONFIRMED' | 'PAYMENT_FAILED' | 'EXPIRED' | 'CANCELLED';
export interface Booking {
  id: string;
  showtimeId: string;
  movieTitle: string;
  cinemaName: string;
  roomName: string;
  startsAt: string;
  status: BookingStatus;
  refund: 'PENDING' | 'REFUNDED' | null;
  totalAmount: number;
  ticketCode: string | null;
  expiresAt: string;
  createdAt: string;
  seats: { seatId: string; label: string; type: SeatType; price: number }[];
}

export interface Payment {
  id: string;
  bookingId: string;
  amount: number;
  status: 'PENDING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'REFUNDED';
  expiresAt: string;
}
