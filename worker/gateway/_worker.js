// Keep the account-specific workers.dev hostname out of client builds.
export default {
  fetch(request, env) {
    return env.UPDATES.fetch(request);
  }
};
