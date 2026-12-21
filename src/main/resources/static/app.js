const customers = [
  { id: "10000000-0000-4000-8000-000000000001", name: "Alex Morgan" },
  { id: "10000000-0000-4000-8000-000000000002", name: "Jamie Patel" }
];

const state = {
  dealerships: [],
  services: [],
  vehicles: [],
  appointments: [],
  selectedAppointmentId: null,
  activeCustomerId: customers[0].id,
  idempotencyKey: "",
  customerLoadSequence: 0,
  appointmentLoadSequence: 0,
  detailLoadSequence: 0
};

const elements = {
  apiStatus: document.querySelector("#apiStatus"),
  apiStatusText: document.querySelector("#apiStatusText"),
  customerSelect: document.querySelector("#customerSelect"),
  dealershipSelect: document.querySelector("#dealershipSelect"),
  serviceSelect: document.querySelector("#serviceSelect"),
  vehicleSelect: document.querySelector("#vehicleSelect"),
  dateInput: document.querySelector("#dateInput"),
  timeInput: document.querySelector("#timeInput"),
  timezoneHint: document.querySelector("#timezoneHint"),
  customFields: document.querySelector("#customFields"),
  customDescription: document.querySelector("#customDescription"),
  endTimeInput: document.querySelector("#endTimeInput"),
  durationSummary: document.querySelector("#durationSummary"),
  idempotencyKey: document.querySelector("#idempotencyKey"),
  availabilityResult: document.querySelector("#availabilityResult"),
  bookingNotice: document.querySelector("#bookingNotice"),
  appointmentList: document.querySelector("#appointmentList"),
  appointmentDetail: document.querySelector("#appointmentDetail"),
  appointmentCount: document.querySelector("#appointmentCount"),
  appointmentBadge: document.querySelector("#appointmentBadge"),
  listCount: document.querySelector("#listCount"),
  customerNameCaption: document.querySelector("#customerNameCaption"),
  appointmentsIntro: document.querySelector("#appointmentsIntro")
};

class ApiRequestError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

async function request(path, options = {}) {
  const headers = new Headers(options.headers || {});
  if (options.body) headers.set("Content-Type", "application/json");

  let response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch {
    throw new ApiRequestError("Could not reach the local API. Make sure the Docker services are running.", 0);
  }

  const text = await response.text();
  let payload = null;
  if (text) {
    try {
      payload = JSON.parse(text);
    } catch {
      payload = null;
    }
  }

  if (!response.ok) {
    const message = payload?.message || `The request failed with HTTP ${response.status}.`;
    throw new ApiRequestError(message, response.status);
  }
  return payload;
}

function customerName(customerId = state.activeCustomerId) {
  return customers.find((customer) => customer.id === customerId)?.name || "Selected customer";
}

function currentDealership() {
  return state.dealerships.find((dealership) => dealership.id === elements.dealershipSelect.value);
}

function currentService() {
  return state.services.find((service) => service.id === elements.serviceSelect.value);
}

function setApiStatus(online, message) {
  elements.apiStatus.classList.toggle("is-online", online);
  elements.apiStatus.classList.toggle("is-offline", !online);
  elements.apiStatusText.textContent = message;
}

function showNotice(message, type = "success") {
  elements.bookingNotice.hidden = false;
  elements.bookingNotice.className = `notice${type === "error" ? " is-error" : type === "warning" ? " is-warning" : ""}`;
  elements.bookingNotice.textContent = message;
}

function clearNotice() {
  elements.bookingNotice.hidden = true;
  elements.bookingNotice.textContent = "";
}

function clearAvailabilityResult() {
  elements.availabilityResult.hidden = true;
  elements.availabilityResult.replaceChildren();
}

function newIdempotencyKey() {
  state.idempotencyKey = globalThis.crypto?.randomUUID?.()
    || `${Date.now()}-${Math.random().toString(16).slice(2)}`;
  elements.idempotencyKey.value = state.idempotencyKey;
}

function setSelectOptions(select, items, labelFor, emptyText) {
  select.replaceChildren();
  if (!items.length) {
    select.add(new Option(emptyText, ""));
    select.disabled = true;
    return;
  }
  select.add(new Option("Choose…", ""));
  for (const item of items) select.add(new Option(labelFor(item), item.id));
  select.disabled = false;
}

function setDefaultDate() {
  const date = new Date();
  date.setDate(date.getDate() + 1);
  while (date.getDay() === 0 || date.getDay() === 6) date.setDate(date.getDate() + 1);
  elements.dateInput.value = toDateInputValue(date);
  elements.dateInput.min = toDateInputValue(new Date());
  elements.timeInput.value = "09:00";
  elements.endTimeInput.value = "10:00";
}

function toDateInputValue(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function zonedDateTimeToIso(dateValue, timeValue, timeZone) {
  const [year, month, day] = dateValue.split("-").map(Number);
  const [hour, minute] = timeValue.split(":").map(Number);
  const targetAsUtc = Date.UTC(year, month - 1, day, hour, minute);
  let candidate = targetAsUtc;
  const formatter = new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23"
  });

  for (let attempt = 0; attempt < 4; attempt += 1) {
    const parts = Object.fromEntries(formatter.formatToParts(new Date(candidate))
      .filter((part) => part.type !== "literal")
      .map((part) => [part.type, Number(part.value)]));
    const observedAsUtc = Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute);
    const adjustment = targetAsUtc - observedAsUtc;
    candidate += adjustment;
    if (adjustment === 0) break;
  }

  const check = Object.fromEntries(formatter.formatToParts(new Date(candidate))
    .filter((part) => part.type !== "literal")
    .map((part) => [part.type, Number(part.value)]));
  if (check.year !== year || check.month !== month || check.day !== day
      || check.hour !== hour || check.minute !== minute) {
    throw new Error("That local time does not exist because of a daylight-saving clock change.");
  }
  return new Date(candidate).toISOString();
}

function currentInterval() {
  const dealership = currentDealership();
  if (!dealership) throw new Error("Choose a dealership first.");
  const service = currentService();
  if (!service) throw new Error("Choose a service type first.");

  const startsAt = zonedDateTimeToIso(elements.dateInput.value, elements.timeInput.value, dealership.timeZone);
  const payload = {
    dealershipId: dealership.id,
    serviceTypeId: service.id,
    startsAt
  };

  if (service.customService) {
    payload.customServiceDescription = elements.customDescription.value.trim();
    payload.endsAt = zonedDateTimeToIso(elements.dateInput.value, elements.endTimeInput.value, dealership.timeZone);
  }
  return payload;
}

function bookingPayload() {
  const interval = currentInterval();
  const vehicleId = elements.vehicleSelect.value;
  if (!vehicleId) throw new Error("Choose a vehicle first.");
  return { ...interval, vehicleId };
}

async function loadDealerships() {
  state.dealerships = await request("/api/v1/dealerships");
  setSelectOptions(elements.dealershipSelect, state.dealerships,
    (dealership) => dealership.name, "No dealerships found");
  if (state.dealerships[0]) {
    elements.dealershipSelect.value = state.dealerships[0].id;
    await loadServices();
  }
}

async function loadServices() {
  const dealership = currentDealership();
  state.services = [];
  setSelectOptions(elements.serviceSelect, [], (service) => service.name, "Loading services…");
  if (!dealership) {
    updateDurationSummary();
    return;
  }
  state.services = await request(`/api/v1/dealerships/${encodeURIComponent(dealership.id)}/services`);
  setSelectOptions(elements.serviceSelect, state.services, (service) => (
    service.customService
      ? `${service.name} · set duration`
      : `${service.name} · ${service.durationMinutes} min`
  ), "No services offered");
  if (state.services[0]) elements.serviceSelect.value = state.services[0].id;
  elements.timezoneHint.textContent = `Times are entered in ${dealership.timeZone} dealership time.`;
  updateServiceFields();
}

async function loadCustomerData() {
  const requestId = ++state.customerLoadSequence;
  const customerId = state.activeCustomerId;
  const headers = { "X-User-Id": customerId };
  const [vehicles, appointments] = await Promise.all([
    request("/api/v1/vehicles", { headers }),
    request("/api/v1/appointments", { headers })
  ]);
  if (requestId !== state.customerLoadSequence || customerId !== state.activeCustomerId) return;
  state.vehicles = vehicles;
  state.appointments = appointments;
  state.selectedAppointmentId = null;
  setSelectOptions(elements.vehicleSelect, vehicles,
    (vehicle) => `${vehicle.make} ${vehicle.model} · ${vehicle.registration}`,
    "No vehicles for this customer");
  if (vehicles[0]) elements.vehicleSelect.value = vehicles[0].id;
  updateAppointmentCount();
  renderAppointments();
  renderEmptyDetails();
  elements.customerNameCaption.textContent = `for ${customerName()}`;
  elements.appointmentsIntro.textContent = `Confirmed visits for ${customerName()}.`;
}

function updateServiceFields() {
  const service = currentService();
  const isCustom = Boolean(service?.customService);
  elements.customFields.hidden = !isCustom;
  elements.customDescription.required = isCustom;
  elements.endTimeInput.required = isCustom;
  updateDurationSummary();
}

function updateDurationSummary() {
  const service = currentService();
  if (!service) {
    elements.durationSummary.textContent = "Select a service to see its duration.";
    return;
  }
  if (service.customService) {
    elements.durationSummary.textContent = "Custom interval · end time and description required";
    return;
  }
  if (!elements.timeInput.value) {
    elements.durationSummary.textContent = `${service.durationMinutes} minutes · choose a start time`;
    return;
  }
  const [hour, minute] = elements.timeInput.value.split(":").map(Number);
  const endMinute = hour * 60 + minute + service.durationMinutes;
  const endHourLabel = String(Math.floor((endMinute % 1440) / 60)).padStart(2, "0");
  const endMinuteLabel = String(endMinute % 60).padStart(2, "0");
  const nextDay = endMinute >= 1440 ? " (next day)" : "";
  elements.durationSummary.textContent = `${service.durationMinutes} minutes · estimated end ${endHourLabel}:${endMinuteLabel}${nextDay}`;
}

function displayDateTime(isoString, timeZone) {
  return new Intl.DateTimeFormat(undefined, {
    timeZone,
    weekday: "short",
    month: "short",
    day: "numeric",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit"
  }).format(new Date(isoString));
}

function formatShortDate(isoString, timeZone) {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone,
    day: "2-digit",
    month: "short"
  }).formatToParts(new Date(isoString));
  return {
    day: parts.find((part) => part.type === "day")?.value || "",
    month: parts.find((part) => part.type === "month")?.value || ""
  };
}

function dealershipName(id) {
  return state.dealerships.find((dealership) => dealership.id === id)?.name || "Service centre";
}

function dealershipTimeZone(id) {
  return state.dealerships.find((dealership) => dealership.id === id)?.timeZone || "UTC";
}

function serviceName(id) {
  const service = state.services.find((item) => item.id === id);
  return service?.name || "Service appointment";
}

function vehicleName(id) {
  const vehicle = state.vehicles.find((item) => item.id === id);
  return vehicle ? `${vehicle.make} ${vehicle.model} · ${vehicle.registration}` : "Vehicle";
}

function updateAppointmentCount() {
  const count = state.appointments.length;
  elements.appointmentCount.textContent = String(count).padStart(2, "0");
  elements.appointmentBadge.textContent = String(count);
  elements.listCount.textContent = `${count} ${count === 1 ? "visit" : "visits"}`;
}

function renderAppointments() {
  elements.appointmentList.replaceChildren();
  if (!state.appointments.length) {
    const empty = document.createElement("div");
    empty.className = "empty-list";
    empty.innerHTML = "<span aria-hidden=\"true\">＋</span><strong>No appointments yet</strong><p>Availability checks are advisory. Confirm a booking to create the first real appointment.</p>";
    elements.appointmentList.append(empty);
    return;
  }

  for (const appointment of state.appointments) {
    const date = formatShortDate(appointment.startsAt, dealershipTimeZone(appointment.dealershipId));
    const row = document.createElement("button");
    row.type = "button";
    row.className = `appointment-row${appointment.id === state.selectedAppointmentId ? " is-selected" : ""}`;
    row.setAttribute("aria-label", `View ${serviceName(appointment.serviceTypeId)} on ${date.month} ${date.day}`);

    const dateTile = document.createElement("span");
    dateTile.className = "date-tile";
    const day = document.createElement("span");
    day.textContent = date.day;
    const month = document.createElement("span");
    month.textContent = date.month;
    dateTile.append(day, month);

    const main = document.createElement("span");
    main.className = "row-main";
    const title = document.createElement("strong");
    title.textContent = appointment.customServiceDescription
      ? `${serviceName(appointment.serviceTypeId)} · ${appointment.customServiceDescription}`
      : serviceName(appointment.serviceTypeId);
    const subtitle = document.createElement("span");
    subtitle.textContent = `${displayDateTime(appointment.startsAt, dealershipTimeZone(appointment.dealershipId))} · ${dealershipName(appointment.dealershipId)}`;
    main.append(title, subtitle);

    const status = document.createElement("span");
    status.className = "row-status";
    status.textContent = appointment.status;
    row.append(dateTile, main, status);
    row.addEventListener("click", () => loadAppointmentDetails(appointment.id));
    elements.appointmentList.append(row);
  }
}

function renderEmptyDetails() {
  elements.appointmentDetail.innerHTML = `
    <div class="detail-empty">
      <span class="detail-empty-icon" aria-hidden="true">↗</span>
      <h3>Appointment details</h3>
      <p>Select a visit to see its assigned bay, technician, time and status.</p>
    </div>`;
}

function addDetailItem(container, label, value, wide = false, idStyle = false) {
  const item = document.createElement("div");
  item.className = `detail-item${wide ? " wide" : ""}`;
  const labelElement = document.createElement("span");
  labelElement.textContent = label;
  const valueElement = document.createElement("strong");
  valueElement.textContent = value || "—";
  if (idStyle) valueElement.className = "detail-id";
  item.append(labelElement, valueElement);
  container.append(item);
}

async function loadAppointmentDetails(appointmentId) {
  const requestId = ++state.detailLoadSequence;
  const customerId = state.activeCustomerId;
  try {
    const appointment = await request(`/api/v1/appointments/${encodeURIComponent(appointmentId)}`, {
      headers: { "X-User-Id": customerId }
    });
    if (requestId !== state.detailLoadSequence || customerId !== state.activeCustomerId) return;
    state.selectedAppointmentId = appointment.id;
    renderAppointments();
    elements.appointmentDetail.replaceChildren();

    const header = document.createElement("div");
    header.className = "detail-head";
    const titleGroup = document.createElement("div");
    const title = document.createElement("h3");
    title.textContent = appointment.customServiceDescription || serviceName(appointment.serviceTypeId);
    const dealership = document.createElement("p");
    dealership.textContent = dealershipName(appointment.dealershipId);
    titleGroup.append(title, dealership);
    const status = document.createElement("span");
    status.className = "detail-status";
    status.textContent = appointment.status;
    header.append(titleGroup, status);

    const grid = document.createElement("div");
    grid.className = "detail-grid";
    addDetailItem(grid, "Vehicle", vehicleName(appointment.vehicleId), true);
    addDetailItem(grid, "Starts", displayDateTime(appointment.startsAt, dealershipTimeZone(appointment.dealershipId)));
    addDetailItem(grid, "Duration", `${appointment.durationMinutes} minutes`);
    addDetailItem(grid, "Service bay", appointment.serviceBayId);
    addDetailItem(grid, "Technician", appointment.technicianId);
    addDetailItem(grid, "Appointment ID", appointment.id, true, true);

    elements.appointmentDetail.append(header, grid);
  } catch (error) {
    showNotice(error.message, "error");
  }
}

function showAvailability(result) {
  const dealership = currentDealership();
  elements.availabilityResult.hidden = false;
  elements.availabilityResult.classList.toggle("is-unavailable", !result.available);
  const title = result.available ? "Time looks available" : "No capacity at this time";
  const timeRange = result.startsAt && result.endsAt
    ? `${displayDateTime(result.startsAt, dealership.timeZone)} — ${new Intl.DateTimeFormat(undefined, {
      timeZone: dealership.timeZone,
      hour: "numeric",
      minute: "2-digit"
    }).format(new Date(result.endsAt))} · ${result.durationMinutes} min`
    : "";
  elements.availabilityResult.replaceChildren();
  const heading = document.createElement("div");
  heading.className = "result-title";
  const icon = document.createElement("span");
  icon.className = "result-check";
  icon.textContent = result.available ? "✓" : "!";
  heading.append(icon, document.createTextNode(title));
  const details = document.createElement("p");
  details.textContent = [
    timeRange,
    result.reason,
    result.available ? "This check does not reserve resources." : ""
  ].filter(Boolean).join(" · ");
  elements.availabilityResult.append(heading, details);
}

async function runAvailabilityCheck() {
  clearNotice();
  if (!document.querySelector("#bookingForm").reportValidity()) return;
  const button = document.querySelector("#checkAvailabilityButton");
  button.disabled = true;
  try {
    const payload = currentInterval();
    const result = await request("/api/v1/availability", {
      method: "POST",
      body: JSON.stringify(payload)
    });
    showAvailability(result);
  } catch (error) {
    showNotice(error.message, error.status === 409 ? "warning" : "error");
  } finally {
    button.disabled = false;
  }
}

async function createBooking() {
  clearNotice();
  if (!document.querySelector("#bookingForm").reportValidity()) return;
  const button = document.querySelector("#bookButton");
  const customerId = state.activeCustomerId;
  button.disabled = true;
  elements.customerSelect.disabled = true;
  try {
    const payload = bookingPayload();
    state.idempotencyKey = elements.idempotencyKey.value.trim();
    if (!state.idempotencyKey) throw new Error("Generate or enter a request key before booking.");
    const appointment = await request("/api/v1/appointments", {
      method: "POST",
      headers: { "X-User-Id": customerId, "Idempotency-Key": state.idempotencyKey },
      body: JSON.stringify(payload)
    });
    showNotice(`Appointment confirmed. The same request key can safely replay this booking.`, "success");
    state.selectedAppointmentId = null;
    await refreshAppointments();
    await loadAppointmentDetails(appointment.id);
  } catch (error) {
    showNotice(error.message, error.status === 409 ? "warning" : "error");
  } finally {
    button.disabled = false;
    elements.customerSelect.disabled = false;
  }
}

async function refreshAppointments() {
  const requestId = ++state.appointmentLoadSequence;
  const customerId = state.activeCustomerId;
  const appointments = await request("/api/v1/appointments", {
    headers: { "X-User-Id": customerId }
  });
  if (requestId !== state.appointmentLoadSequence || customerId !== state.activeCustomerId) return;
  state.appointments = appointments;
  updateAppointmentCount();
  renderAppointments();
  if (state.selectedAppointmentId
      && state.appointments.some((appointment) => appointment.id === state.selectedAppointmentId)) {
    await loadAppointmentDetails(state.selectedAppointmentId);
  } else {
    state.selectedAppointmentId = null;
    renderEmptyDetails();
  }
}

function activateView(viewId) {
  for (const panel of document.querySelectorAll(".view-panel")) panel.hidden = panel.id !== viewId;
  for (const tab of document.querySelectorAll(".view-tab")) {
    const active = tab.dataset.view === viewId;
    tab.classList.toggle("is-active", active);
    if (active) tab.setAttribute("aria-current", "page");
    else tab.removeAttribute("aria-current");
  }
  if (viewId === "appointmentsView") {
    refreshAppointments().catch((error) => showNotice(error.message, "error"));
  }
}

async function onCustomerChange() {
  state.activeCustomerId = elements.customerSelect.value;
  state.vehicles = [];
  state.appointments = [];
  state.selectedAppointmentId = null;
  state.appointmentLoadSequence += 1;
  state.detailLoadSequence += 1;
  setSelectOptions(elements.vehicleSelect, [], (vehicle) => vehicle.registration, "Loading vehicles…");
  updateAppointmentCount();
  renderAppointments();
  renderEmptyDetails();
  elements.customerNameCaption.textContent = `for ${customerName()}`;
  elements.appointmentsIntro.textContent = `Confirmed visits for ${customerName()}.`;
  clearNotice();
  try {
    await loadCustomerData();
    setApiStatus(true, "Local API connected");
  } catch (error) {
    setApiStatus(false, "API unavailable");
    showNotice(error.message, "error");
  }
}

async function initialize() {
  newIdempotencyKey();
  setDefaultDate();
  try {
    const health = await request("/actuator/health");
    if (health?.status !== "UP") throw new Error("The API health check is not UP.");
    await loadDealerships();
    await loadCustomerData();
    setApiStatus(true, "Local API connected");
  } catch (error) {
    setApiStatus(false, "API unavailable");
    showNotice(error.message, "error");
  }
}

document.querySelectorAll(".view-tab").forEach((tab) => {
  tab.addEventListener("click", () => activateView(tab.dataset.view));
});
document.querySelector("#openAppointmentsButton").addEventListener("click", () => activateView("appointmentsView"));
document.querySelector("#checkAvailabilityButton").addEventListener("click", runAvailabilityCheck);
document.querySelector("#bookButton").addEventListener("click", createBooking);
document.querySelector("#refreshAppointmentsButton").addEventListener("click", () => {
  refreshAppointments().catch((error) => showNotice(error.message, "error"));
});
document.querySelector("#newKeyButton").addEventListener("click", () => {
  newIdempotencyKey();
  showNotice("New request key generated.", "success");
});
elements.customerSelect.addEventListener("change", onCustomerChange);
elements.dealershipSelect.addEventListener("change", () => {
  clearNotice();
  clearAvailabilityResult();
  loadServices().catch((error) => showNotice(error.message, "error"));
});
elements.serviceSelect.addEventListener("change", () => {
  clearAvailabilityResult();
  updateServiceFields();
});
elements.vehicleSelect.addEventListener("change", clearAvailabilityResult);
elements.timeInput.addEventListener("input", () => {
  clearAvailabilityResult();
  updateDurationSummary();
});
elements.dateInput.addEventListener("input", clearAvailabilityResult);
elements.customDescription.addEventListener("input", clearAvailabilityResult);
elements.endTimeInput.addEventListener("input", clearAvailabilityResult);

initialize();
