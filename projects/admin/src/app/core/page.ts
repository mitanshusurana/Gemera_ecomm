/** One page of a Spring Data result, as every paged admin endpoint returns it. */
export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}
