import { AGE_LABEL } from '../format';
import type { AgeRating } from '../types';

// The colours Vietnamese cinemas use for each age rating.
export function AgeBadge({ rating }: { rating: AgeRating }) {
  return (
    <span className={`age age-${rating.toLowerCase()}`} title={AGE_LABEL[rating]}>
      {rating}
    </span>
  );
}
